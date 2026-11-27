package com.kousei.kaorios.system

import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.data.FrameworkSettingsHelper
import com.kousei.kaorios.data.HmaConfig
import com.kousei.kaorios.data.HmaConfigSerializer
import com.kousei.kaorios.data.KeyboxXmlValidator
import org.json.JSONArray
import org.json.JSONObject

/**
 * Điều khiển module Zygisk `kaorioshelper` thông qua CLI native `helperctl`.
 * Mọi lệnh đều thực thi qua root shell với ranh giới đối số rõ ràng; không ghi
 * trực tiếp file dữ liệu hay đọc cấu hình chưa ẩn nhạy cảm lên giao diện.
 */
class KaoriosHelperControl(private val systemManager: SystemManager) {

    companion object {
        const val MODULE_ID = "kaorioshelper"
        const val MODULE_DIR = "/data/adb/modules/kaorioshelper"
        const val HELPERCTL_SCRIPT = "/data/adb/modules/kaorioshelper/helperctl.sh"
        const val STAGING_DIR = "/data/adb/.kaorios_stage"
        const val MAX_STAGE_BYTES = 16 * 1024 * 1024

        val CONFIG_ENGINES = listOf("pif", "hma", "copg", "tee", "kaorios")
        val RUNTIME_ENGINES = listOf("pif", "hma", "copg", "tee")

        private val PIF_INT_FLAGS = setOf("spoofBuild", "spoofProps", "spoofProvider", "spoofSignature")
        private val COPG_UPPER_FIELD_MAP = mapOf(
            "MODEL" to "model",
            "BRAND" to "brand",
            "MANUFACTURER" to "manufacturer",
            "DEVICE" to "device",
            "PRODUCT" to "product",
            "FINGERPRINT" to "fingerprint",
            "RELEASE" to "release"
        )
        private val KAORIOS_SCALAR_BOOLEANS = listOf(
            KaoriosFramework.KAORIOS_SPOOF_PHOTOS,
            KaoriosFramework.KAORIOS_SPOOF_NETFLIX,
            KaoriosFramework.KAORIOS_SPOOF_DISNEY_PLUS,
            KaoriosFramework.KAORIOS_SPOOF_MESSENGER_CHATHEAD,
            KaoriosFramework.KAORIOS_SPOOF_PIXEL_APPS,
            KaoriosFramework.KAORIOS_SPOOF_MEIZU_MUSIC,
            KaoriosFramework.KAORIOS_SPOOF_GMS,
            KaoriosFramework.KAORIOS_SPOOF_VENDING,
            KaoriosFramework.KAORIOS_FAKEGAPPS_SPOOF,
            "kaorios_spoof_fakegapps",
            KaoriosFramework.KAORIOS_SPOOF_GAMEPROPS,
            KaoriosFramework.KAORIOS_SECURE_FLAG,
            KaoriosFramework.KAORIOS_HIDE_APP_WORK,
            KaoriosFramework.KAORIOS_HIDE_DEV_WORK,
            KaoriosFramework.KAORIOS_SECURE_FLAG_WORK,
            KaoriosFramework.KAORIOS_KEYBOX_ENABLED,
            KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL,
            KaoriosFramework.KAORIOS_ALWAYS_STRONG,
            KaoriosFramework.KAORIOS_ADVANCED_FEATURES,
            "kaorios_hide_usb_charging"
        )
        private val KAORIOS_SCALAR_STRINGS = listOf(
            KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE,
            KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE,
            KaoriosFramework.KAORIOS_SECURITY_PATCH,
            KaoriosFramework.KAORIOS_MANAGER_PACKAGE
        )

        fun normalizeCopgPayloadForSet(rawJson: String, enabledOverride: Boolean? = null): String {
            val trimmed = rawJson.trim()
            val input = if (trimmed.isEmpty()) JSONObject() else JSONObject(trimmed)
            if (input.has("profiles") || input.has("packages")) {
                if (enabledOverride != null) {
                    input.put("enabled", enabledOverride)
                }
                return input.toString(2) + "\n"
            }
            val gamesObj = input.optJSONObject("games")
                ?: input.optJSONObject("PACKAGES_CONFIG")
                ?: extractFlatGamesObject(input)
            val profiles = convertGamesToProfiles(gamesObj)
            val out = JSONObject()
            val enabled = enabledOverride ?: input.optBoolean("enabled", profiles.length() > 0)
            out.put("enabled", enabled)
            out.put("profiles", profiles)
            return out.toString(2) + "\n"
        }

        private fun extractFlatGamesObject(input: JSONObject): JSONObject {
            val flat = JSONObject()
            val keys = input.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = input.optJSONObject(key)
                if (key.contains('.') && obj != null) {
                    flat.put(key, obj)
                }
            }
            if (flat.length() == 0) {
                throw IllegalArgumentException("COPG JSON missing games/profiles object")
            }
            return flat
        }

        private fun convertGamesToProfiles(gamesObj: JSONObject): JSONObject {
            val profiles = JSONObject()
            val pkgIter = gamesObj.keys()
            while (pkgIter.hasNext()) {
                val pkg = pkgIter.next()
                val props = gamesObj.optJSONObject(pkg) ?: continue
                val nativeProfile = JSONObject()
                val customProps = JSONObject()
                val fieldIter = props.keys()
                while (fieldIter.hasNext()) {
                    val key = fieldIter.next()
                    val value = props.optString(key, "").trim()
                    if (value.isEmpty()) continue
                    val mapped = COPG_UPPER_FIELD_MAP[key]
                    if (mapped != null) {
                        nativeProfile.put(mapped, value)
                    } else if (key == "HARDWARE") {
                        customProps.put("ro.hardware", value)
                    } else if (key == "ID") {
                        customProps.put("ro.build.id", value)
                    } else {
                        customProps.put(key, value)
                    }
                }
                if (customProps.length() > 0) {
                    nativeProfile.put("props", customProps)
                }
                if (!nativeProfile.has("plt_hook")) {
                    nativeProfile.put("plt_hook", true)
                }
                profiles.put(pkg, nativeProfile)
            }
            return profiles
        }

        fun normalizePifPayloadForSet(raw: String): Result<String> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                return Result.failure(IllegalArgumentException("PIF configuration is empty"))
            }
            val obj = if (trimmed.startsWith("{")) {
                runCatching { JSONObject(trimmed) }.getOrElse {
                    return Result.failure(IllegalArgumentException("Invalid PIF JSON: ${it.message}"))
                }
            } else {
                val parsed = JSONObject()
                trimmed.lineSequence().forEach { rawLine ->
                    val line = rawLine.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@forEach
                    val eq = line.indexOf('=')
                    if (eq <= 0) {
                        return Result.failure(IllegalArgumentException("Invalid PIF property line"))
                    }
                    val k = line.substring(0, eq).trim()
                    val vRaw = line.substring(eq + 1).trim()
                    val hashIdx = vRaw.indexOf('#')
                    val v = (if (hashIdx >= 0) vRaw.substring(0, hashIdx) else vRaw).trim()
                    if (k.isEmpty() || v.isEmpty()) {
                        return Result.failure(IllegalArgumentException("Invalid PIF property entry"))
                    }
                    parsed.put(k, v)
                }
                parsed
            }
            val normalized = JSONObject()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val rawVal = obj.opt(k)
                when {
                    k == "enabled" && rawVal is String -> {
                        normalized.put(k, FrameworkSettingsHelper.settingToBool(rawVal, false))
                    }
                    k in PIF_INT_FLAGS && rawVal is String -> {
                        val b = FrameworkSettingsHelper.settingToBool(rawVal, false)
                        normalized.put(k, if (b) 1 else 0)
                    }
                    (k == "SECURITY_PATCH" || k == "VERSION.SECURITY_PATCH") && rawVal is String -> {
                        val trimmedDate = rawVal.trim()
                        val isoDate = if (trimmedDate.length == 8 && trimmedDate.all { it.isDigit() }) {
                            "${trimmedDate.substring(0, 4)}-${trimmedDate.substring(4, 6)}-${trimmedDate.substring(6, 8)}"
                        } else {
                            trimmedDate
                        }
                        normalized.put(k, isoDate)
                    }
                    else -> normalized.put(k, rawVal)
                }
            }
            return Result.success(normalized.toString(2) + "\n")
        }

        fun adaptHmaConfigForHelper(config: HmaConfig): Result<String> {
            if (config.webViewProtection || config.detailLog ||
                config.ignoredPackagesForPresets.isNotEmpty() ||
                config.installSourceSpoof.isNotEmpty() ||
                config.settingTemplates.isNotEmpty()
            ) {
                return Result.failure(
                    IllegalStateException("HMA config uses settings/WebView policies unsupported by helperctl sync adapter")
                )
            }
            val scopeObj = JSONObject()
            for ((caller, rule) in config.scope) {
                if (rule.useWhitelist || rule.extraOppositeAppList.isNotEmpty() ||
                    rule.hideInstallationSource || rule.hideSystemInstallationSource ||
                    rule.excludeTargetInstallationSource || rule.applyPresets.isNotEmpty() ||
                    rule.applySettingTemplates.isNotEmpty() || rule.applySettingsPresets.isNotEmpty()
                ) {
                    return Result.failure(
                        IllegalStateException("HMA rule for $caller uses whitelist/opposite/preset policies not representable safely")
                    )
                }
                val targets = sortedSetOf<String>()
                rule.extraAppList.map { it.trim() }.filter { it.isNotEmpty() }.forEach { targets.add(it) }
                for (tplName in rule.applyTemplates) {
                    if (caller == "com.google.android.gms" || caller == "com.google.android.gsf") {
                        return Result.failure(
                            IllegalStateException("HMA template expansion is not permitted for $caller")
                        )
                    }
                    val members = config.templates[tplName]
                        ?: return Result.failure(
                            IllegalStateException("HMA template '$tplName' referenced by $caller is missing")
                        )
                    members.map { it.trim() }.filter { it.isNotEmpty() }.forEach { targets.add(it) }
                }
                val arr = JSONArray()
                targets.forEach { arr.put(it) }
                scopeObj.put(caller, arr)
            }
            val out = JSONObject()
            out.put("configVersion", HmaConfig.CONFIG_VERSION)
            out.put("scope", scopeObj)
            return Result.success(out.toString(2) + "\n")
        }
    }

    data class CommandResult(
        val success: Boolean,
        val exitCode: Int,
        val stdout: String,
        val stderr: String
    ) {
        val summaryMessage: String
            get() {
                val combined = listOf(stdout.trim(), stderr.trim())
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")
                return if (success) {
                    combined.ifEmpty { "Exit 0" }
                } else {
                    val base = combined.ifEmpty { "Exit $exitCode" }
                    "$base (exit $exitCode; inspect status before retrying)"
                }
            }
    }

    data class HelperCapabilities(
        val configSet: Boolean = false,
        val configValidate: Boolean = false,
        val configRollback: Boolean = false,
        val settingsGlobalSync: Boolean = false,
        val configMigration: Boolean = false,
        val recoverableConfigTransactions: Boolean = false,
        val runtimeAckV2: Boolean = false,
        val redactedConfigRead: Boolean = false,
        val atomicMultiFileSnapshot: Boolean = false,
        val structuredMutationErrors: Boolean = false,
        val deviceVerification: Boolean = false,
        val screenCapture: Boolean = false
    ) {
        fun activeNames(): List<String> = buildList {
            if (configSet) add("configSet")
            if (configValidate) add("configValidate")
            if (configRollback) add("configRollback")
            if (settingsGlobalSync) add("settingsGlobalSync")
            if (configMigration) add("configMigration")
            if (recoverableConfigTransactions) add("recoverableConfigTransactions")
            if (runtimeAckV2) add("runtimeAckV2")
            if (redactedConfigRead) add("redactedConfigRead")
            if (atomicMultiFileSnapshot) add("atomicMultiFileSnapshot")
            if (structuredMutationErrors) add("structuredMutationErrors")
            if (deviceVerification) add("deviceVerification")
            if (screenCapture) add("screenCapture")
        }
    }

    data class HelperVersionInfo(
        val moduleId: String,
        val version: String,
        val protocolVersion: Int,
        val statusSchemaVersion: Int,
        val capabilities: HelperCapabilities
    )

    data class EngineStatusInfo(
        val name: String,
        val installed: Boolean,
        val enabled: Boolean,
        val configValid: Boolean,
        val runtimeAvailable: Boolean,
        val processLoaded: Boolean,
        val hookRegistered: Boolean,
        val hookInitialized: String,
        val runtimeObserved: Boolean,
        val deviceVerified: Boolean,
        val storedGeneration: Long,
        val requestedGeneration: Long,
        val appliedGeneration: Long,
        val lastError: String,
        val lastRuntimeEvent: String,
        val lastRuntimeTimestamp: Long,
        val lastVerifiedTimestamp: Long,
        val pendingReload: Boolean,
        val status: String,
        val details: String
    )

    data class HelperStatusInfo(
        val schemaVersion: Int,
        val moduleId: String,
        val moduleVersion: String,
        val moduleActive: Boolean,
        val engines: Map<String, EngineStatusInfo>
    )

    data class HelperProbeSnapshot(
        val rootAvailable: Boolean,
        val installed: Boolean,
        val versionInfo: HelperVersionInfo? = null,
        val statusInfo: HelperStatusInfo? = null,
        val error: String? = null
    )

    fun runHelperctl(vararg args: String): CommandResult {
        val parts = mutableListOf("sh", SystemManager.shellSingleQuote(HELPERCTL_SCRIPT))
        args.forEach { parts.add(SystemManager.shellSingleQuote(it)) }
        val cmd = parts.joinToString(" ")
        val res = systemManager.runSuDetailed(cmd)
            ?: return CommandResult(false, -1, "", "Root execution unavailable or timed out")
        return CommandResult(res.exitCode == 0, res.exitCode, res.stdout, res.stderr)
    }

    private fun stagePayloadAndRun(
        payload: String,
        buildArgs: (stagedFileExpr: String) -> List<String>
    ): CommandResult {
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)
        if (payloadBytes.size > MAX_STAGE_BYTES) {
            return CommandResult(false, 1, "", "Payload exceeds 16 MiB staging limit")
        }
        val cmdArgs = buildArgs("\"\$_STAGE\"").joinToString(" ")
        val qDir = SystemManager.shellSingleQuote(STAGING_DIR)
        val qScript = SystemManager.shellSingleQuote(HELPERCTL_SCRIPT)
        val script = """
            umask 077
            mkdir -p $qDir || exit 1
            [ -d $qDir ] && [ ! -L $qDir ] || exit 1
            chmod 700 $qDir || exit 1
            _STAGE="${STAGING_DIR}/stage.${'$'}${'$'}.${'$'}(date +%s%N 2>/dev/null || echo 0)"
            trap 'rm -f "${'$'}_STAGE"' EXIT INT TERM
            cat > "${'$'}_STAGE" || exit 1
            chmod 600 "${'$'}_STAGE" || exit 1
            sh $qScript $cmdArgs
        """.trimIndent()
        val res = systemManager.runSuDetailed(script, stdinBytes = payloadBytes)
            ?: return CommandResult(false, -1, "", "Root execution unavailable or timed out")
        return CommandResult(res.exitCode == 0, res.exitCode, res.stdout, res.stderr)
    }

    fun isModuleInstalled(): Boolean {
        val qDir = SystemManager.shellSingleQuote(MODULE_DIR)
        val qProp = SystemManager.shellSingleQuote("$MODULE_DIR/module.prop")
        val qScript = SystemManager.shellSingleQuote(HELPERCTL_SCRIPT)
        return systemManager.runSuSuccess(
            "[ -d $qDir ] && [ ! -L $qDir ] && [ -f $qProp ] && [ -f $qScript ]"
        )
    }

    fun getVersion(): CommandResult = runHelperctl("version", "--json")

    fun getStatus(): CommandResult = runHelperctl("status", "--json")

    fun probe(backend: KsuBackend = KsuManagerControl.activeBackend()): HelperProbeSnapshot {
        if (backend.isIpcActive) {
            backend.probeHelper()?.let { return it }
        }
        if (!systemManager.checkRootAccess()) {
            return HelperProbeSnapshot(
                rootAvailable = false,
                installed = false,
                error = "Root access unavailable"
            )
        }
        if (!isModuleInstalled()) {
            return HelperProbeSnapshot(
                rootAvailable = true,
                installed = false
            )
        }
        val vRes = getVersion()
        val versionInfo = if (vRes.success) parseVersionJson(vRes.stdout) else null
        val sRes = getStatus()
        val statusInfo = if (sRes.success) parseStatusJson(sRes.stdout) else null
        val error = when {
            !vRes.success && !sRes.success -> vRes.summaryMessage.ifBlank { sRes.summaryMessage }
            versionInfo == null && vRes.success -> "Malformed version JSON from helperctl"
            statusInfo == null && sRes.success -> "Malformed status JSON from helperctl"
            !sRes.success -> sRes.summaryMessage
            !vRes.success -> vRes.summaryMessage
            else -> null
        }
        return HelperProbeSnapshot(
            rootAvailable = true,
            installed = true,
            versionInfo = versionInfo,
            statusInfo = statusInfo,
            error = error
        )
    }

    fun setEngineEnabled(engine: String, enabled: Boolean): CommandResult {
        if (engine !in RUNTIME_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported runtime engine: $engine")
        }
        return runHelperctl(if (enabled) "enable" else "disable", engine)
    }

    fun reload(engineOrAll: String = "all"): CommandResult {
        if (engineOrAll != "all" && engineOrAll !in RUNTIME_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported runtime engine: $engineOrAll")
        }
        return runHelperctl("reload", engineOrAll)
    }

    fun configSync(engineOrAll: String = "all"): CommandResult {
        if (engineOrAll != "all" && engineOrAll !in CONFIG_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported config engine: $engineOrAll")
        }
        return runHelperctl("config", "sync", engineOrAll)
    }

    fun configMigrate(engineOrAll: String = "all"): CommandResult {
        if (engineOrAll != "all" && engineOrAll !in CONFIG_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported config engine: $engineOrAll")
        }
        return runHelperctl("config", "migrate", engineOrAll)
    }

    fun configRollback(engine: String): CommandResult {
        if (engine !in CONFIG_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported config engine: $engine")
        }
        return runHelperctl("config", "rollback", engine)
    }

    fun configValidate(engine: String, payload: String? = null): CommandResult {
        if (engine !in CONFIG_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported config engine: $engine")
        }
        return if (payload == null) {
            runHelperctl("config", "validate", engine)
        } else {
            stagePayloadAndRun(payload) { staged ->
                listOf(
                    SystemManager.shellSingleQuote("config"),
                    SystemManager.shellSingleQuote("validate"),
                    SystemManager.shellSingleQuote(engine),
                    staged
                )
            }
        }
    }

    fun configGetRedacted(engine: String): CommandResult {
        if (engine !in CONFIG_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported config engine: $engine")
        }
        return runHelperctl("config", "get", "--redacted", engine)
    }

    fun configSet(engine: String, payload: String): CommandResult {
        if (engine !in CONFIG_ENGINES) {
            return CommandResult(false, 1, "", "Unsupported config engine: $engine")
        }
        return stagePayloadAndRun(payload) { staged ->
            listOf(
                SystemManager.shellSingleQuote("config"),
                SystemManager.shellSingleQuote("set"),
                SystemManager.shellSingleQuote(engine),
                staged
            )
        }
    }

    fun buildEnginePayloadFromAppSettings(engine: String): Result<String?> {
        return when (engine) {
            "pif" -> {
                val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_PIF_CONFIG, null)
                    ?.trim()?.takeIf { it.isNotEmpty() } ?: return Result.success(null)
                normalizePifPayloadForSet(raw).map { it }
            }
            "copg" -> {
                val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_GAMEPROPS_JSON, null)
                    ?.trim()?.takeIf { it.isNotEmpty() } ?: return Result.success(null)
                val toggleRaw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_SPOOF_GAMEPROPS, null)
                val toggleOverride = toggleRaw?.takeIf { it.isNotBlank() }?.let {
                    FrameworkSettingsHelper.settingToBool(it, false)
                }
                runCatching { normalizeCopgPayloadForSet(raw, toggleOverride) }
            }
            "hma" -> {
                val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_HMA_CONFIG, null)
                    ?.trim()?.takeIf { it.isNotEmpty() } ?: return Result.success(null)
                val decoded = HmaConfigSerializer.decode(raw)
                    ?: return Result.failure(IllegalArgumentException("Invalid HMA JSON in Settings.Global"))
                adaptHmaConfigForHelper(decoded).map { it }
            }
            "tee" -> {
                val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_XML, null)
                    ?.takeIf { it.isNotBlank() } ?: return Result.success(null)
                runCatching { KeyboxXmlValidator.cleanAndValidate(raw, null) }
            }
            "kaorios" -> {
                val globals = JSONObject()
                for (key in KAORIOS_SCALAR_BOOLEANS) {
                    val value = systemManager.getGlobalString(key, null)
                        ?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: continue
                    globals.put(key, if (FrameworkSettingsHelper.settingToBool(value, false)) "1" else "0")
                }
                for (key in KAORIOS_SCALAR_STRINGS) {
                    val value = systemManager.getGlobalString(key, null)
                        ?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: continue
                    globals.put(key, value)
                }
                if (globals.length() == 0) {
                    Result.success(null)
                } else {
                    val root = JSONObject()
                    root.put("schemaVersion", 1)
                    root.put("settingsGlobal", globals)
                    Result.success(root.toString(2) + "\n")
                }
            }
            else -> Result.failure(IllegalArgumentException("Unsupported config engine: $engine"))
        }
    }

    fun pushEngineFromAppSettings(engine: String): CommandResult {
        val payloadRes = buildEnginePayloadFromAppSettings(engine)
        val payload = payloadRes.getOrElse { err ->
            return CommandResult(false, 1, "", err.message ?: "Failed to prepare payload for $engine")
        }
        if (payload == null) {
            return CommandResult(true, 0, "No Settings.Global value configured for $engine", "")
        }
        return configSet(engine, payload)
    }

    fun parseVersionJson(json: String): HelperVersionInfo? = try {
        val obj = JSONObject(json)
        val capsObj = obj.optJSONObject("capabilities") ?: JSONObject()
        HelperVersionInfo(
            moduleId = obj.optString("moduleId", ""),
            version = obj.optString("version", ""),
            protocolVersion = obj.optInt("protocolVersion", 0),
            statusSchemaVersion = obj.optInt("statusSchemaVersion", 0),
            capabilities = HelperCapabilities(
                configSet = capsObj.optBoolean("configSet", false),
                configValidate = capsObj.optBoolean("configValidate", false),
                configRollback = capsObj.optBoolean("configRollback", false),
                settingsGlobalSync = capsObj.optBoolean("settingsGlobalSync", false),
                configMigration = capsObj.optBoolean("configMigration", false),
                recoverableConfigTransactions = capsObj.optBoolean("recoverableConfigTransactions", false),
                runtimeAckV2 = capsObj.optBoolean("runtimeAckV2", false),
                redactedConfigRead = capsObj.optBoolean("redactedConfigRead", false),
                atomicMultiFileSnapshot = capsObj.optBoolean("atomicMultiFileSnapshot", false),
                structuredMutationErrors = capsObj.optBoolean("structuredMutationErrors", false),
                deviceVerification = capsObj.optBoolean("deviceVerification", false),
                screenCapture = capsObj.optBoolean("screenCapture", false)
            )
        )
    } catch (_: Throwable) {
        null
    }

    fun parseStatusJson(json: String): HelperStatusInfo? = try {
        val obj = JSONObject(json)
        val enginesObj = obj.optJSONObject("engines")
        val engines = LinkedHashMap<String, EngineStatusInfo>()
        enginesObj?.keys()?.forEach { key ->
            enginesObj.optJSONObject(key)?.let { eng ->
                engines[key] = EngineStatusInfo(
                    name = key,
                    installed = eng.optBoolean("installed", false),
                    enabled = eng.optBoolean("enabled", false),
                    configValid = eng.optBoolean("configValid", false),
                    runtimeAvailable = eng.optBoolean("runtimeAvailable", false),
                    processLoaded = eng.optBoolean("processLoaded", false),
                    hookRegistered = eng.optBoolean("hookRegistered", false),
                    hookInitialized = eng.optString("hookInitialized", "NOT_INITIALIZED"),
                    runtimeObserved = eng.optBoolean("runtimeObserved", false),
                    deviceVerified = eng.optBoolean("deviceVerified", false),
                    storedGeneration = eng.optLong("storedGeneration", 0L),
                    requestedGeneration = eng.optLong("requestedGeneration", 0L),
                    appliedGeneration = eng.optLong("appliedGeneration", 0L),
                    lastError = eng.optString("lastError", ""),
                    lastRuntimeEvent = eng.optString("lastRuntimeEvent", "NONE"),
                    lastRuntimeTimestamp = eng.optLong("lastRuntimeTimestamp", 0L),
                    lastVerifiedTimestamp = eng.optLong("lastVerifiedTimestamp", 0L),
                    pendingReload = eng.optBoolean("pendingReload", false),
                    status = eng.optString("status", "UNKNOWN"),
                    details = eng.optString("details", "")
                )
            }
        }
        val moduleObj = obj.optJSONObject("module")
        HelperStatusInfo(
            schemaVersion = obj.optInt("schemaVersion", 0),
            moduleId = moduleObj?.optString("id", "").orEmpty(),
            moduleVersion = moduleObj?.optString("version", "").orEmpty(),
            moduleActive = moduleObj?.optBoolean("active", false) ?: false,
            engines = engines
        )
    } catch (_: Throwable) {
        null
    }
}
