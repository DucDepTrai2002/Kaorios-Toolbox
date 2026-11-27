package com.kousei.kaorios.system

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Đọc/ghi Settings và force-stop theo thứ tự:
 * 1) [KaoriosFramework] (đồng bộ cache ROM)
 * 2) API trực tiếp [Settings] trong app (không qua helper)
 * 3) Nếu vẫn thất bại và không có root fallback: [GlobalWriteResult.suggestFallback] / [ForceStopResult.suggestFallback]
 *
 * **Fallback + root:** `settings get/put` và `am force-stop`; có thể gọi [grantSelfSettingsPermissionsViaRoot] khi bật fallback.
 */
class SystemManager(
    private val context: Context,
    fallbackEnabled: Boolean = false
) {

    private val cr = context.contentResolver

    var isFallbackEnabled: Boolean = fallbackEnabled

    var lastRuntimeInitResult: RuntimeInitResult? = null
        private set

    suspend fun initializeRuntimeState(): RuntimeInitResult = withContext(Dispatchers.IO) {
        val migrationOk = migrateLegacyBlacklistSettingIfNeeded()
        val syncResult = syncManagerPackage()
        val res = RuntimeInitResult(
            blacklistMigrationSuccess = migrationOk,
            managerPackageSync = syncResult
        )
        lastRuntimeInitResult = res
        res
    }

    internal fun removeLegacyNexAlloySettingsIfNeeded(): Boolean =
        removeLegacyGlobalKeysOnce(KEY_NEXALLOY_REMOVAL_V2, LEGACY_NEXALLOY_KEYS)

    /** Key của tính năng "Ẩn gói Toolbox" đã gỡ; DEX cũ vẫn đọc nó nên phải xoá hẳn. */
    internal fun removeLegacyHideToolboxSettingIfNeeded(): Boolean =
        removeLegacyGlobalKeysOnce(KEY_HIDE_TOOLBOX_REMOVAL_V1, listOf(LEGACY_HIDE_TOOLBOX_KEY))

    /**
     * Xoá đúng các key Global này một lần. ContentResolver trước; nếu bị từ chối và bật
     * fallback root thì dùng `settings delete`. Thất bại → false, flag không lưu, lần sau thử lại.
     * Lưu pending trước khi xoá; nếu bump [KaoriosFramework.KAORIOS_TIME] thất bại thì lần sau thử lại.
     */
    private fun removeLegacyGlobalKeysOnce(doneKey: String, keys: List<String>): Boolean = synchronized(sMigrationLock) {
        val prefs = context.getSharedPreferences(PREFS_MIGRATION, Context.MODE_PRIVATE)
        if (prefs.getBoolean(doneKey, false)) return@synchronized true
        val pendingKey = "${doneKey}_epoch_pending"
        val root by lazy { useRootForSettings() }
        var epochPending = prefs.getBoolean(pendingKey, false)
        var allRemoved = true
        for (name in keys) {
            val present = try {
                Settings.Global.getString(cr, name) != null
            } catch (_: Exception) {
                null
            }
            if (present == false) continue
            if (present == null && !root) {
                allRemoved = false
                break
            }
            if (!epochPending) {
                if (!prefs.edit().putBoolean(pendingKey, true).commit()) return@synchronized false
                epochPending = true
            }
            val direct = present == true && try {
                cr.delete(Settings.Global.getUriFor(name), null, null) == 1
            } catch (_: Exception) {
                false
            }
            if (!direct && !(root && runSuSuccess("settings delete global ${shellSingleQuote(name)}"))) {
                allRemoved = false
                break
            }
        }
        if (epochPending) {
            val directEpoch = bumpKaoriosTimeViaSettings(cr)
            if (!directEpoch.success && !(root && rootBumpKaoriosTime().success)) return@synchronized false
        }
        if (!allRemoved) return@synchronized false
        prefs.edit().putBoolean(doneKey, true).putBoolean(pendingKey, false).commit()
    }

    private fun migrateLegacyBlacklistSettingIfNeeded(): Boolean {
        if (sBlacklistMigrationDone) return true
        return synchronized(sMigrationLock) {
            if (sBlacklistMigrationDone) return@synchronized true
            val prefs = context.getSharedPreferences(PREFS_MIGRATION, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_BLACKLIST_MIGRATION_V1, false)) {
                sBlacklistMigrationDone = true
                return@synchronized true
            }
            try {
                val res = putGlobalString("is_blocked_sr", "0")
                if (res.success || res.valueWritten) {
                    prefs.edit().putBoolean(KEY_BLACKLIST_MIGRATION_V1, true).apply()
                    sBlacklistMigrationDone = true
                    true
                } else {
                    false
                }
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun syncManagerPackage(): GlobalWriteResult {
        return try {
            val currentPkg = context.packageName
            val stored = getGlobalString(KaoriosFramework.KAORIOS_MANAGER_PACKAGE, "")
            if (stored != currentPkg && currentPkg.isNotBlank()) {
                putGlobalString(KaoriosFramework.KAORIOS_MANAGER_PACKAGE, currentPkg)
            } else {
                GlobalWriteResult(success = true, suggestFallback = false, valueWritten = true, epochUpdated = true)
            }
        } catch (_: Throwable) {
            GlobalWriteResult(success = false, suggestFallback = true, valueWritten = false, epochUpdated = false)
        }
    }

    val helperControl: KaoriosHelperControl by lazy { KaoriosHelperControl(this) }

    @Volatile
    private var cachedHelperVersion: String? = null

    @Volatile
    private var cachedHelperActive: Boolean = false

    @Volatile
    private var cachedHasFramework: Boolean? = null

    @Volatile
    private var cachedRootAccess: Boolean = false

    @Volatile
    private var lastRootCheckMs: Long = 0L

    private fun hasFrameworkFast(): Boolean {
        cachedHasFramework?.let { return it }
        val present = !ToolboxBackend.detect { KaoriosFramework.getFrameworkVersion() }.frameworkVersion.isNullOrBlank()
        cachedHasFramework = present
        return present
    }

    private fun useRootForSettings(): Boolean =
        (isFallbackEnabled || (!hasFrameworkFast() && cachedHelperActive)) && checkRootAccess()

    companion object {
        private val helperAutoSyncExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "KaoriosModuleAutoSync").apply { isDaemon = true }
        }
        private val diagLogBuffer = java.util.ArrayDeque<String>(64)

        private fun appendDiagLog(msg: String) {
            synchronized(diagLogBuffer) {
                if (diagLogBuffer.size >= 50) diagLogBuffer.removeFirst()
                val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
                diagLogBuffer.addLast("[$ts] $msg")
            }
        }
        private const val PREFS_MIGRATION = "kaorios_system_migration"
        private const val KEY_BLACKLIST_MIGRATION_V1 = "legacy_blacklist_migration_v1_done"
        private const val KEY_NEXALLOY_REMOVAL_V2 = "legacy_kaorios_nexalloy_settings_removed_v2"
        private const val KEY_HIDE_TOOLBOX_REMOVAL_V1 = "legacy_hide_toolbox_setting_removed_v1"
        private const val LEGACY_HIDE_TOOLBOX_KEY = "kaorios_hide_toolbox_package"
        private val LEGACY_NEXALLOY_KEYS = listOf("kaorios_nexalloy_enabled") + listOf(
            "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.facebook.katana",
            "com.instagram.android", "com.instagram.barcelona", "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill", "com.twitter.android", "com.reddit.frontpage",
            "com.soundcloud.android", "com.zing.zalo", "com.google.android.gm",
            "com.google.android.googlequicksearchbox", "com.alltrails.alltrails", "com.strava",
            "com.microblink.photomath", "ch.protonvpn.android"
        ).map { "kaorios_nexalloy_app_$it" }

        private val sMigrationLock = Any()

        @Volatile
        private var sBlacklistMigrationDone = false

        internal fun resetMigrationStateForTest() {
            sBlacklistMigrationDone = false
        }

        private val sTimeLock = Any()

        @Volatile
        private var sLastEpochTime = 0L

        private const val MAX_SETTINGS_VALUE_LEN = 128000
        private const val MAX_SU_STREAM_BYTES = 16 * 1024 * 1024

        internal fun shellSingleQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

        /** Match Java String.trim() and KaoriosFramework boolean parsing. */
        internal fun isEnabledSettingValue(value: String?): Boolean {
            val trimmed = value?.trim { it <= ' ' } ?: return false
            return trimmed == "1" || trimmed.equals("true", ignoreCase = true)
        }
    }

    internal fun shellSingleQuote(s: String): String = Companion.shellSingleQuote(s)

    private data class SuResult(val exitCode: Int, val output: String)

    data class SuDetailedResult(val exitCode: Int, val stdout: String, val stderr: String)

    private fun drainStreamBounded(stream: java.io.InputStream, maxBytes: Int): String {
        val baos = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        stream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                val remaining = maxBytes - total
                if (remaining > 0) {
                    val toWrite = minOf(n, remaining)
                    baos.write(buf, 0, toWrite)
                    total += toWrite
                }
            }
        }
        return baos.toString(Charsets.UTF_8.name())
    }

    internal fun runSuDetailed(
        cmd: String,
        stdinBytes: ByteArray? = null,
        timeoutSeconds: Long = 45L
    ): SuDetailedResult? {
        return try {
            val process = ProcessBuilder("su", "-c", cmd).start()
            var outText = ""
            var errText = ""
            val outThread = thread(start = true, isDaemon = true, name = "KaoriosSuOut") {
                outText = runCatching {
                    drainStreamBounded(process.inputStream, MAX_SU_STREAM_BYTES)
                }.getOrDefault("")
            }
            val errThread = thread(start = true, isDaemon = true, name = "KaoriosSuErr") {
                errText = runCatching {
                    drainStreamBounded(process.errorStream, MAX_SU_STREAM_BYTES)
                }.getOrDefault("")
            }
            val inThread = if (stdinBytes != null) {
                thread(start = true, isDaemon = true, name = "KaoriosSuIn") {
                    runCatching {
                        process.outputStream.use { os ->
                            os.write(stdinBytes)
                            os.flush()
                        }
                    }
                }
            } else {
                runCatching { process.outputStream.close() }
                null
            }
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroy()
                if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
                outThread.join(1_000)
                errThread.join(1_000)
                inThread?.join(1_000)
                return null
            }
            inThread?.join(2_000)
            outThread.join(2_000)
            errThread.join(2_000)
            SuDetailedResult(process.exitValue(), outText, errText)
        } catch (_: Exception) {
            null
        }
    }

    private fun runSu(cmd: String): SuResult? {
        return try {
            val process = ProcessBuilder("su", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            val drainer = thread(start = true, isDaemon = true, name = "KaoriosSuDrain") {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (output.length < 1_048_576) {
                            output.append(line).append('\n')
                        }
                    }
                }
            }
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroy()
                if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
                drainer.join(1_000)
                return null
            }
            drainer.join()
            SuResult(process.exitValue(), output.toString().trim())
        } catch (_: Exception) {
            null
        }
    }

    internal fun runSuSilent(cmd: String): String? =
        runSu(cmd)?.takeIf { it.exitCode == 0 }?.output

    internal fun runSuSuccess(cmd: String): Boolean =
        runSu(cmd)?.exitCode == 0

    private fun rootSettingsGet(table: String, name: String): String? {
        val out = runSuSilent("settings get $table ${shellSingleQuote(name)}") ?: return null
        if (out == "null" || out.isEmpty()) return null
        return out
    }

    private fun rootSettingsPut(table: String, name: String, value: String): Boolean {
        if (value.length > MAX_SETTINGS_VALUE_LEN) {
            return false
        }
        val cmd = "settings put $table ${shellSingleQuote(name)} ${shellSingleQuote(value)}"
        if (cmd.toByteArray(Charsets.UTF_8).size > 120_000) {
            return false
        }
        return runSuSuccess(cmd)
    }

    /**
     * Cấp [android.Manifest.permission.WRITE_SETTINGS], [WRITE_SECURE_SETTINGS] (và thử WRITE_GLOBAL_SETTINGS) cho package app qua `pm grant`.
     * Chỉ gọi khi đã có root; một số quyền có thể không grant được trên mọi API.
     */
    fun grantSelfSettingsPermissionsViaRoot(): Boolean {
        if (!checkRootAccess()) return false
        val pkg = context.packageName
        val qPkg = shellSingleQuote(pkg)
        var anyOk = false
        if (runSuSuccess("pm grant $qPkg android.permission.WRITE_SETTINGS")) anyOk = true
        if (runSuSuccess("pm grant $qPkg android.permission.WRITE_SECURE_SETTINGS")) anyOk = true
        runSuSuccess("pm grant $qPkg android.permission.WRITE_GLOBAL_SETTINGS")
        return anyOk
    }

    fun detectBackend(): ToolboxBackend = ToolboxBackend.detect(
        { KaoriosFramework.getFrameworkVersion() },
        { cachedHelperVersion to cachedHelperActive },
        {
            val ipcActive = KsuManagerControl.isAweYukiIpcActiveCached()
            val snapshot = KsuManagerControl.getCachedAweYukiStatus()
            Triple(ipcActive, snapshot?.helperVersion, snapshot?.availability)
        }
    )

    suspend fun probeHelperModule(): KaoriosHelperControl.HelperProbeSnapshot = withContext(Dispatchers.IO) {
        val snapshot = helperControl.probe()
        cachedHelperVersion = snapshot.versionInfo?.version ?: snapshot.statusInfo?.moduleVersion
        cachedHelperActive = snapshot.installed && (snapshot.statusInfo?.moduleActive == true)
        snapshot
    }

    suspend fun detectBackendWithHelper(probeRootIfNeeded: Boolean = false): ToolboxBackend = withContext(Dispatchers.IO) {
        KsuManagerControl.getAweYukiStatus(freshProbe = probeRootIfNeeded)
        if (probeRootIfNeeded || isFallbackEnabled || cachedHelperVersion != null || !hasFrameworkFast()) {
            probeHelperModule()
        }
        detectBackend()
    }

    internal suspend fun checkPluginModules(): PluginInventory = withContext(Dispatchers.IO) {
        PluginInventory.parse(runSuSilent(PluginInventory.probeCommand))
    }

    fun runHelperctl(action: String): HelperctlResult {
        val res = when (action) {
            "status" -> helperControl.getStatus()
            "hma" -> helperControl.reload("hma")
            "enable-copg" -> helperControl.setEngineEnabled("copg", true)
            "disable-copg" -> helperControl.setEngineEnabled("copg", false)
            "enable-tee" -> helperControl.setEngineEnabled("tee", true)
            "disable-tee" -> helperControl.setEngineEnabled("tee", false)
            else -> return HelperctlResult(false, "Unsupported action: $action")
        }
        return HelperctlResult(res.success, res.summaryMessage)
    }

    fun helperSetEngineEnabled(engine: String, enabled: Boolean): KaoriosHelperControl.CommandResult =
        helperControl.setEngineEnabled(engine, enabled)

    fun helperReload(engineOrAll: String = "all"): KaoriosHelperControl.CommandResult =
        helperControl.reload(engineOrAll)

    fun helperConfigSync(engineOrAll: String = "all"): KaoriosHelperControl.CommandResult =
        helperControl.configSync(engineOrAll)

    fun helperConfigMigrate(engineOrAll: String = "all"): KaoriosHelperControl.CommandResult =
        helperControl.configMigrate(engineOrAll)

    fun helperConfigRollback(engine: String): KaoriosHelperControl.CommandResult =
        helperControl.configRollback(engine)

    fun helperConfigValidate(engine: String, payload: String? = null): KaoriosHelperControl.CommandResult =
        helperControl.configValidate(engine, payload)

    fun helperConfigGetRedacted(engine: String): KaoriosHelperControl.CommandResult =
        helperControl.configGetRedacted(engine)

    fun helperConfigSet(engine: String, payload: String): KaoriosHelperControl.CommandResult =
        helperControl.configSet(engine, payload)

    fun pushAllAppConfigsToHelper(): Map<String, KaoriosHelperControl.CommandResult> {
        val results = LinkedHashMap<String, KaoriosHelperControl.CommandResult>()
        for (engine in KaoriosHelperControl.CONFIG_ENGINES) {
            results[engine] = helperControl.pushEngineFromAppSettings(engine)
        }
        return results
    }

    fun setModuleEnabled(moduleId: String, enabled: Boolean): Boolean {
        if (!PluginInventory.isValidModuleId(moduleId)) return false
        val dir = "/data/adb/modules/$moduleId"
        val path = "$dir/disable"
        val cmd = if (enabled) "rm -f ${shellSingleQuote(path)}" else "touch ${shellSingleQuote(path)}"
        return runSuSuccess("[ -d ${shellSingleQuote(dir)} ] && [ ! -L ${shellSingleQuote(dir)} ] && " +
            "[ -f ${shellSingleQuote("$dir/module.prop")} ] && [ ! -L ${shellSingleQuote("$dir/module.prop")} ] && " +
            "[ ! -L ${shellSingleQuote(path)} ] && $cmd")
    }

    fun setModuleRemoved(moduleId: String, removed: Boolean): Boolean {
        if (!PluginInventory.isValidModuleId(moduleId)) return false
        val dir = "/data/adb/modules/$moduleId"
        val path = "$dir/remove"
        val cmd = if (removed) "touch ${shellSingleQuote(path)}" else "rm -f ${shellSingleQuote(path)}"
        return runSuSuccess("[ -d ${shellSingleQuote(dir)} ] && [ ! -L ${shellSingleQuote(dir)} ] && " +
            "[ -f ${shellSingleQuote("$dir/module.prop")} ] && [ ! -L ${shellSingleQuote("$dir/module.prop")} ] && " +
            "[ ! -L ${shellSingleQuote(path)} ] && $cmd")
    }

    fun readCopgConfig(): String? =
        helperControl.configGetRedacted("copg").takeIf { it.success }?.stdout

    fun writeCopgConfig(jsonString: String): Boolean {
        val normalized = runCatching {
            org.json.JSONObject(jsonString)
            KaoriosHelperControl.normalizeCopgPayloadForSet(jsonString)
        }.getOrNull() ?: return false
        return helperControl.configSet("copg", normalized).success
    }

    fun checkCopgConfig(): Boolean =
        helperControl.configValidate("copg").success

    fun installModuleZip(zipFile: java.io.File): HelperctlResult {
        if (!zipFile.exists() || !zipFile.isFile) return HelperctlResult(false, "Module file not found")
        val backend = KsuManagerControl.activeBackend()
        if (backend.isIpcActive) {
            val (ok, msg) = backend.installModuleZip(zipFile.absolutePath)
            if (ok) return HelperctlResult(true, msg)
        }
        if (!checkRootAccess()) return HelperctlResult(false, "Root access unavailable")
        val safeZip = shellSingleQuote(zipFile.absolutePath)
        val cmd = """
            if command -v magisk >/dev/null 2>&1; then
                magisk --install-module $safeZip
            elif [ -x /data/adb/ksu/bin/ksud ]; then
                /data/adb/ksu/bin/ksud module install $safeZip
            elif command -v ksud >/dev/null 2>&1; then
                ksud module install $safeZip
            elif command -v apm >/dev/null 2>&1; then
                apm module install $safeZip
            elif [ -x /data/adb/ap/bin/apm ]; then
                /data/adb/ap/bin/apm module install $safeZip
            else
                echo "No supported root module installer found"
                exit 1
            fi
        """.trimIndent()
        val res = runSu(cmd) ?: return HelperctlResult(false, "Execution failed")
        return HelperctlResult(res.exitCode == 0, res.output)
    }

    fun isFrameworkInstalled(): Boolean = detectBackend().hasFramework

    fun isAdvancedFeaturesEnabled(): Boolean = isEnabledSettingValue(
        getGlobalString(KaoriosFramework.KAORIOS_ADVANCED_FEATURES, null)
    )

    fun checkRootAccess(forceRefresh: Boolean = false): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh && lastRootCheckMs > 0L && (now - lastRootCheckMs) < 2_000L) {
            return cachedRootAccess
        }
        val result = runSu("id")
        val granted = result != null && result.exitCode == 0 && result.output.contains("uid=0")
        cachedRootAccess = granted
        lastRootCheckMs = now
        return granted
    }

    /**
     * Kiểm tra resetprop binary có sẵn hay không.
     * @return null nếu không có, hoặc path của binary nếu có.
     */
    fun checkResetpropAvailable(): String? {
        val backend = KsuManagerControl.activeBackend()
        if (backend.isIpcActive && backend.isResetpropAvailable()) {
            return "aweyuki-ipc://resetprop"
        }
        if (!checkRootAccess()) return null
        for (path in listOf(
            "/data/adb/ksu/bin/resetprop",
            "/data/adb/ksu/bin/resetprop_x",
            "/system/xbin/resetprop",
            "/system/bin/resetprop"
        )) {
            if (java.io.File(path).exists()) {
                return path
            }
        }
        // thử lệnh which
        val out = runSuSilent("which resetprop")
        if (out != null && out.isNotEmpty() && !out.contains("not found")) {
            return out.trim()
        }
        return null
    }

    /**
     * Chạy resetprop với các flag tùy chọn.
     * @param flags ví dụ "-n" hoặc "-p -n" (có thể empty)
     * @param name tên property (ví dụ "persist.kaorios.kousei")
     * @param value giá trị mới (null để xóa property)
     */
    fun runResetprop(flags: String, name: String, value: String?): Boolean {
        val backend = KsuManagerControl.activeBackend()
        if (backend.isIpcActive && value != null && flags.isBlank()) {
            if (backend.setResetprop(flags, name, value)) {
                return true
            }
        }
        if (!checkRootAccess()) return false
        val resetpropBinary = checkResetpropAvailable()?.takeUnless { it.startsWith("aweyuki-ipc://") }
            ?: run {
                for (path in listOf(
                    "/data/adb/ksu/bin/resetprop",
                    "/data/adb/ksu/bin/resetprop_x",
                    "/system/xbin/resetprop",
                    "/system/bin/resetprop"
                )) {
                    if (java.io.File(path).exists()) return@run path
                }
                runSuSilent("which resetprop")?.trim()?.takeIf { it.isNotEmpty() && !it.contains("not found") }
            }
            ?: return false
        val valueArg = if (value != null) " ${shellSingleQuote(value)}" else ""
        val flagArg = flags.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { shellSingleQuote(it) }
            .let { if (it.isEmpty()) "" else " $it" }
        val cmd = "${shellSingleQuote(resetpropBinary)}$flagArg ${shellSingleQuote(name)}$valueArg"
        return runSuSuccess(cmd)
    }

    fun getSELinuxStatus(): String {
        try {
            val file = java.io.File("/sys/fs/selinux/enforce")
            if (file.exists()) {
                val status = file.readText().trim()
                if (status == "1") return "Enforcing"
                if (status == "0") return "Permissive"
            }
        } catch (e: Exception) {
            // ignore
        }

        val propStatus = getProp("ro.boot.selinux", "")
        if (propStatus.isNotEmpty()) {
            return propStatus.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }

        return try {
            val process = Runtime.getRuntime().exec("getenforce")
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            process.waitFor()
            if (output.isNotEmpty()) output else "Unknown"
        } catch (e: Exception) {
            "Unknown"
        }
    }

    fun getProp(key: String, def: String): String {
        if (useRootForSettings()) {
            return runSuSilent("getprop ${shellSingleQuote(key)}")?.takeIf { it.isNotEmpty() } ?: def
        }
        return try {
            KaoriosFramework.getProp(key, def)
        } catch (e: Throwable) {
            def
        }
    }

    fun setProp(key: String, value: String): Boolean {
        if (useRootForSettings()) {
            return runSuSuccess("setprop ${shellSingleQuote(key)} ${shellSingleQuote(value)}")
        }
        return try {
            KaoriosFramework.setProp(key, value)
            true
        } catch (e: Throwable) {
            false
        }
    }

    fun getDeviceInfo(type: String): String {
        return try {
            KaoriosFramework.getDeviceInfo(type)
        } catch (e: Throwable) {
            val publicInfo = when (type) {
                "marketname", "model" -> Build.MODEL
                "brand" -> Build.BRAND
                "manufacturer" -> Build.MANUFACTURER
                "product" -> Build.PRODUCT
                "device" -> Build.DEVICE
                "fingerprint" -> Build.FINGERPRINT
                "android_ver" -> Build.VERSION.RELEASE
                "sdk_int" -> Build.VERSION.SDK_INT.toString()
                "security_patch" -> Build.VERSION.SECURITY_PATCH
                else -> null
            }
            if (publicInfo != null) return publicInfo
            if (useRootForSettings() && type == "serial") {
                runSuSilent("getprop ro.serialno") ?: context.getString(R.string.error_msg, e.message)
            } else {
                context.getString(R.string.not_found)
            }
        }
    }

    fun getSystemString(name: String, def: String? = null): String? {
        if (useRootForSettings()) {
            return rootSettingsGet("system", name) ?: def
        }
        return try {
            KaoriosFramework.getSystemString(cr, name)
        } catch (e: Throwable) {
            null
        } ?: try {
            Settings.System.getString(cr, name)
        } catch (e: Throwable) {
            null
        } ?: def
    }

    fun putSystemString(name: String, value: String): GlobalWriteResult {
        if (useRootForSettings()) {
            val ok = rootSettingsPut("system", name, value)
            return GlobalWriteResult(success = ok, suggestFallback = !ok)
        }
        var ok = try {
            KaoriosFramework.putSystemString(cr, name, value)
        } catch (e: Throwable) {
            false
        }
        if (!ok) {
            ok = try {
                Settings.System.putString(cr, name, value)
            } catch (e: Throwable) {
                false
            }
        }
        return GlobalWriteResult(success = ok, suggestFallback = !ok)
    }

    fun getSecureString(name: String, def: String? = null): String? {
        if (useRootForSettings()) {
            return rootSettingsGet("secure", name) ?: def
        }
        return try {
            KaoriosFramework.getSecureString(cr, name)
        } catch (e: Throwable) {
            null
        } ?: try {
            Settings.Secure.getString(cr, name)
        } catch (e: Throwable) {
            null
        } ?: def
    }

    fun putSecureString(name: String, value: String): GlobalWriteResult {
        if (useRootForSettings()) {
            val ok = rootSettingsPut("secure", name, value)
            return GlobalWriteResult(success = ok, suggestFallback = !ok)
        }
        var ok = try {
            KaoriosFramework.putSecureString(cr, name, value)
        } catch (e: Throwable) {
            false
        }
        if (!ok) {
            ok = try {
                Settings.Secure.putString(cr, name, value)
            } catch (e: Throwable) {
                false
            }
        }
        return GlobalWriteResult(success = ok, suggestFallback = !ok)
    }

    fun readGlobalConfig(name: String): Result<String?> = runCatching {
        try {
            Settings.Global.getString(cr, name)
        } catch (e: Throwable) {
            if (useRootForSettings()) {
                val result = runSu("settings get global ${shellSingleQuote(name)}")
                check(result != null && result.exitCode == 0) { "Unable to read global setting" }
                result.output.takeUnless { it == "null" || it.isEmpty() }
            } else {
                throw e
            }
        }
    }

    fun getGlobalString(name: String, def: String? = null): String? {
        val fw = try {
            KaoriosFramework.getGlobalString(cr, name)
        } catch (_: Throwable) {
            null
        }
        if (fw != null) return fw
        return try {
            Settings.Global.getString(cr, name) ?: def
        } catch (_: Throwable) {
            if (useRootForSettings()) rootSettingsGet("global", name) ?: def else def
        }
    }

    fun putGlobalString(name: String, value: String): GlobalWriteResult {
        val result = writeGlobalString(name, value)
        if (!result.valueWritten) return result

        val verified = verifyGlobalWriteResult(result, value, getGlobalString(name)) { mirrorAttestationToSecure(name, value) }
        if (verified.valueWritten) {
            scheduleAutoSyncToModule(name)
        }
        return verified
    }

    private fun engineForSettingKey(name: String): String? = when (name) {
        KaoriosFramework.KAORIOS_PIF_CONFIG,
        KaoriosFramework.KAORIOS_SPOOF_GMS,
        KaoriosFramework.KAORIOS_SPOOF_VENDING -> "pif"
        KaoriosFramework.KAORIOS_HMA_CONFIG,
        "kaorios_hide_app_list_targets",
        KaoriosFramework.KAORIOS_HIDE_DEV,
        KaoriosFramework.KAORIOS_ADVANCED_FEATURES -> "hma"
        KaoriosFramework.KAORIOS_GAMEPROPS_JSON,
        KaoriosFramework.KAORIOS_SPOOF_GAMEPROPS -> "copg"
        KaoriosFramework.KAORIOS_TARGET_TXT,
        KaoriosFramework.KAORIOS_KEYBOX_XML,
        KaoriosFramework.KAORIOS_KEYBOX_HW_XML,
        KaoriosFramework.KAORIOS_KEYBOX_RKP_XML,
        KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE,
        KaoriosFramework.KAORIOS_KEYBOX_ENABLED,
        KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL,
        KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE,
        KaoriosFramework.KAORIOS_ALWAYS_STRONG,
        KaoriosFramework.KAORIOS_SECURITY_PATCH -> "tee"
        else -> if (name.startsWith("kaorios_")) "kaorios" else null
    }

    private fun scheduleAutoSyncToModule(settingKey: String) {
        val engine = engineForSettingKey(settingKey) ?: return
        try {
            helperAutoSyncExecutor.execute {
                runCatching {
                    if (!checkRootAccess()) return@runCatching
                    val probe = helperControl.probe()
                    if (!probe.installed) return@runCatching
                    val pushRes = helperControl.pushEngineFromAppSettings(engine)
                    appendDiagLog("auto-sync [$engine] ($settingKey): ${if (pushRes.success) "OK" else "FAIL: ${pushRes.summaryMessage}"}")
                    if (pushRes.success && engine != "kaorios") {
                        helperControl.reload(engine)
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun getRecentDiagnosticsLogs(): List<String> = synchronized(diagLogBuffer) {
        diagLogBuffer.toList()
    }

    fun readModuleAndFrameworkLogcat(maxLines: Int = 80): String {
        val appLogs = getRecentDiagnosticsLogs()
        val sysLogs = if (checkRootAccess()) {
            runCatching {
                runSuSilent("logcat -d -t 250 | grep -i -E 'kaorios|kaorioshelper|zn-daemon|zn-zygisk|TrickyStore' | tail -n $maxLines")
            }.getOrNull().orEmpty()
        } else {
            ""
        }
        return buildString {
            if (appLogs.isNotEmpty()) {
                appendLine("=== App Auto-Sync Log ===")
                appLogs.forEach { appendLine(it) }
                appendLine()
            }
            appendLine("=== System / Module Logcat ===")
            if (sysLogs.isNotBlank()) {
                append(sysLogs.trimEnd())
            } else {
                append("(Không có log hoặc chưa có quyền root)")
            }
        }
    }

    private fun writeGlobalString(name: String, value: String): GlobalWriteResult {
        if (useRootForSettings()) {
            val ok = rootSettingsPut("global", name, value)
            if (ok) {
                val epoch = rootBumpKaoriosTime()
                syncGlobalCacheAfterDirectPut(name, value)
                return if (epoch.success) {
                    GlobalWriteResult(
                        success = true,
                        suggestFallback = false,
                        valueWritten = true,
                        epochUpdated = true
                    )
                } else {
                    GlobalWriteResult(
                        success = false,
                        suggestFallback = epoch.suggestFallback,
                        valueWritten = true,
                        epochUpdated = false
                    )
                }
            }
            return GlobalWriteResult(
                success = false,
                suggestFallback = true,
                valueWritten = false,
                epochUpdated = false
            )
        }

        val fwOk = try {
            KaoriosFramework.putGlobalString(cr, name, value)
        } catch (e: Throwable) {
            false
        }
        if (fwOk) {
            return GlobalWriteResult(
                success = true,
                suggestFallback = false,
                valueWritten = true,
                epochUpdated = true
            )
        }
        return putGlobalStringViaSettings(name, value)
    }

    // The framework put API does not report epoch failure, so flags use this non-root path.
    private fun putGlobalStringViaSettings(name: String, value: String): GlobalWriteResult {
        return try {
            val put = Settings.Global.putString(cr, name, value)
            if (put) {
                val epoch = bumpKaoriosTimeViaSettings(cr)
                syncGlobalCacheAfterDirectPut(name, value)
                if (epoch.success) {
                    GlobalWriteResult(
                        success = true,
                        suggestFallback = false,
                        valueWritten = true,
                        epochUpdated = true
                    )
                } else {
                    GlobalWriteResult(
                        success = false,
                        suggestFallback = epoch.suggestFallback,
                        valueWritten = true,
                        epochUpdated = false
                    )
                }
            } else {
                GlobalWriteResult(
                    success = false,
                    suggestFallback = true,
                    valueWritten = false,
                    epochUpdated = false
                )
            }
        } catch (e: Throwable) {
            GlobalWriteResult(
                success = false,
                suggestFallback = true,
                valueWritten = false,
                epochUpdated = false
            )
        }
    }

    /**
     * The framework reads Settings.Global first and uses Settings.Secure only as a
     * fallback when Global is absent. Mirroring Secure keeps legacy readers current;
     * a Secure failure must not fail the write that already landed in Global.
     */
    private fun mirrorAttestationToSecure(name: String, value: String): Boolean {
        val secureName = when (name) {
            KaoriosFramework.KAORIOS_TARGET_TXT ->
                KaoriosFramework.SECURE_SPOOF_TRICKYSTORE_TARGET
            KaoriosFramework.KAORIOS_KEYBOX_XML ->
                KaoriosFramework.SECURE_SPOOF_TRICKYSTORE_KEYBOX
            KaoriosFramework.KAORIOS_SECURITY_PATCH ->
                KaoriosFramework.SECURE_SPOOF_TRICKYSTORE_PATCH
            KaoriosFramework.KAORIOS_PIF_CONFIG ->
                KaoriosFramework.SECURE_SPOOF_PIF_CONFIG
            else -> return true
        }
        val result = putSecureString(secureName, value)
        if (!result.success) {
            System.err.println("Failed to mirror $name to Secure setting $secureName")
            return false
        }
        return true
    }

    private fun syncGlobalCacheAfterDirectPut(name: String, value: String) {
        try {
            KaoriosFramework.syncGlobalCacheAfterDirectPut(name, value)
        } catch (_: LinkageError) {
            // A missing/older framework has no cache API to sync. The Settings write
            // already succeeded; do not report it as failed (or crash the root tier).
        }
    }

    /**
     * Bump [KaoriosFramework.KAORIOS_TIME] khi không qua [KaoriosFramework.putGlobalString].
     * Dùng khi fallback qua [Settings.Global] trực tiếp hoặc root.
     */
    private fun bumpKaoriosTimeViaSettings(cr: android.content.ContentResolver): GlobalWriteResult {
        return try {
            val previous = runCatching {
                Settings.Global.getString(cr, KaoriosFramework.KAORIOS_TIME)
                    ?.trim()?.toLongOrNull() ?: 0L
            }.getOrDefault(0L)
            val next = synchronized(sTimeLock) {
                val t = maxOf(System.currentTimeMillis(), previous + 1L, sLastEpochTime + 1L)
                sLastEpochTime = t
                t
            }.toString()
            val ok = Settings.Global.putString(cr, KaoriosFramework.KAORIOS_TIME, next)
            if (ok) syncGlobalCacheAfterDirectPut(KaoriosFramework.KAORIOS_TIME, next)
            GlobalWriteResult(success = ok, suggestFallback = !ok)
        } catch (_: Throwable) {
            GlobalWriteResult(success = false, suggestFallback = true)
        }
    }

    private fun rootBumpKaoriosTime(): GlobalWriteResult {
        return try {
            val previous = runCatching {
                rootSettingsGet("global", KaoriosFramework.KAORIOS_TIME)
                    ?.trim()?.toLongOrNull() ?: 0L
            }.getOrDefault(0L)
            val next = synchronized(sTimeLock) {
                val t = maxOf(System.currentTimeMillis(), previous + 1L, sLastEpochTime + 1L)
                sLastEpochTime = t
                t
            }.toString()
            val ok = rootSettingsPut("global", KaoriosFramework.KAORIOS_TIME, next)
            if (ok) syncGlobalCacheAfterDirectPut(KaoriosFramework.KAORIOS_TIME, next)
            GlobalWriteResult(success = ok, suggestFallback = !ok)
        } catch (_: Throwable) {
            GlobalWriteResult(success = false, suggestFallback = true)
        }
    }

    fun reboot(reason: String?) {
        if (useRootForSettings()) {
            val cmd = when (reason) {
                "recovery" -> "reboot recovery"
                "bootloader" -> "reboot bootloader"
                "fastboot" -> "reboot fastboot"
                else -> "reboot"
            }
            runSuSilent(cmd)
            return
        }
        try {
            KaoriosFramework.rebootDevice(context, reason)
        } catch (e: Throwable) {
        }
    }

    private fun forceStopViaFramework(packageName: String): Boolean =
        try {
            KaoriosFramework.forceStopApp(context, packageName)
        } catch (_: Throwable) {
            false
        }

    private fun forceStopDirect(packageName: String): Boolean {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val method: Method = am.javaClass.getMethod("forceStopPackage", String::class.java)
            method.isAccessible = true
            method.invoke(am, packageName)
            true
        } catch (e: Throwable) {
            false
        }
    }

    fun forceStopApp(packageName: String): ForceStopResult {

        if (useRootForSettings()) {
            val ok = runSuSuccess("am force-stop ${shellSingleQuote(packageName)}")
            return ForceStopResult(success = ok, suggestFallback = !ok)
        }
        var ok = forceStopViaFramework(packageName)
        if (!ok) {
            ok = forceStopDirect(packageName)
        }
        return ForceStopResult(success = ok, suggestFallback = !ok)
    }

    fun forceStopPlayStoresAfterIntegrityChange(): List<ForceStopResult> {
        return listOf(
            forceStopApp("com.android.vending"),
            forceStopApp("com.google.android.gms")
        )
    }
}

internal fun verifyGlobalWriteResult(
    result: GlobalWriteResult,
    expectedValue: String,
    readBack: String?,
    mirror: () -> Boolean
): GlobalWriteResult {
    if (!result.valueWritten) return result.copy(readBackVerified = false, secureMirrored = false)
    val verified = readBack != null && readBack == expectedValue
    // Mirror only the value that was actually observed in Settings.Global; copying an
    // unverified value into Secure would leave the legacy fallback pointing at data the
    // canonical store never accepted.
    val mirrored = verified && mirror()
    return result.copy(
        // The Secure mirror is a convenience copy for legacy readers. The canonical
        // value already landed in Settings.Global, so a mirror failure is reported
        // through isPartial instead of failing the whole write.
        success = result.success && verified,
        readBackVerified = verified,
        secureMirrored = mirrored
    )
}

data class HelperctlResult(val success: Boolean, val output: String)

data class GlobalWriteResult(
    val success: Boolean,
    /** true khi mọi đường không-root đều thất bại hoặc root thất bại — gợi ý bật fallback / kiểm tra root. */
    val suggestFallback: Boolean,
    val valueWritten: Boolean = success,
    val epochUpdated: Boolean = success,
    val secureMirrored: Boolean = true,
    val readBackVerified: Boolean = success
) {
    /** Aggregate a multi-setting operation without hiding an earlier failure. */
    fun combinedWith(other: GlobalWriteResult): GlobalWriteResult = GlobalWriteResult(
        success = success && other.success,
        suggestFallback = suggestFallback || other.suggestFallback,
        valueWritten = valueWritten && other.valueWritten,
        epochUpdated = epochUpdated && other.epochUpdated,
        secureMirrored = secureMirrored && other.secureMirrored,
        readBackVerified = readBackVerified && other.readBackVerified
    )

    val isPartial: Boolean
        get() = (valueWritten && !epochUpdated) || (valueWritten && !secureMirrored) ||
            (valueWritten && !readBackVerified)
}

enum class RuntimeInitWarning {
    BLACKLIST_MIGRATION_FAILED,
    MANAGER_PACKAGE_SYNC_FAILED,
    MANAGER_PACKAGE_PARTIAL_WRITE
}

data class RuntimeInitResult(
    val blacklistMigrationSuccess: Boolean,
    val managerPackageSync: GlobalWriteResult
) {
    val warnings: List<RuntimeInitWarning>
        get() = buildList {
            if (!blacklistMigrationSuccess) {
                add(RuntimeInitWarning.BLACKLIST_MIGRATION_FAILED)
            }
            if (!managerPackageSync.success) {
                if (managerPackageSync.isPartial) {
                    add(RuntimeInitWarning.MANAGER_PACKAGE_PARTIAL_WRITE)
                } else {
                    add(RuntimeInitWarning.MANAGER_PACKAGE_SYNC_FAILED)
                }
            }
        }

    val isSuccess: Boolean
        get() = blacklistMigrationSuccess && managerPackageSync.success
    val hasWarning: Boolean
        get() = warnings.isNotEmpty()
}

data class ForceStopResult(
    val success: Boolean,
    val suggestFallback: Boolean
)
