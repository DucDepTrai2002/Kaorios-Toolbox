package com.kousei.kaorios.system

import android.content.Context
import android.content.pm.PackageManager
import com.kousei.kaorios.nativebridge.IpcResult
import com.kousei.kaorios.nativebridge.NativeToolbox
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class KsuBackendKind {
    AWEYUKI_IPC,
    LEGACY_SU,
}

data class AweYukiStatusSnapshot(
    val apiVersion: Int = IpcResult.API_VERSION_V1,
    val helperVersion: String = "",
    val availability: String = "UNAVAILABLE",
    val moduleLoaded: Boolean = false,
    val processHooked: Boolean = false,
    val appliedGeneration: Long = 0L,
    val supportedOperations: List<String> = emptyList(),
    val supportedAbi: List<String> = emptyList(),
    val errorCode: String? = null,
) {
    val isReady: Boolean
        get() = availability == "READY" && moduleLoaded
}

internal interface AweYukiIpcGateway {
    fun isAvailable(): Boolean
    fun getCapabilities(): IpcResult
    fun getStatus(probe: Boolean = false): IpcResult
    fun applyConfiguration(
        requestId: String,
        expectedGeneration: Long,
        desiredGeneration: Long,
        configuration: JSONObject,
    ): IpcResult
    fun diagnostics(freshProbe: Boolean = false): IpcResult
    fun featureGet(id: String): IpcResult
    fun featureSet(id: String, value: Long): IpcResult
    fun moduleList(): IpcResult
    fun moduleEnable(id: String): IpcResult
    fun moduleDisable(id: String): IpcResult
    fun moduleUninstall(id: String): IpcResult
    fun moduleInstall(zipPath: String): IpcResult
    fun moduleAction(id: String): IpcResult
    fun allowlistGet(allow: Boolean = true): IpcResult
    fun resetpropGet(name: String): IpcResult
    fun resetpropSet(name: String, value: String): IpcResult
}

internal object NativeAweYukiIpcGateway : AweYukiIpcGateway {
    override fun isAvailable(): Boolean = NativeToolbox.isAweYukiIpcAvailable()
    override fun getCapabilities(): IpcResult = NativeToolbox.getCapabilities()
    override fun getStatus(probe: Boolean): IpcResult = NativeToolbox.getStatus(probe = probe)
    override fun applyConfiguration(
        requestId: String,
        expectedGeneration: Long,
        desiredGeneration: Long,
        configuration: JSONObject,
    ): IpcResult = NativeToolbox.applyConfiguration(
        requestId = requestId,
        expectedGeneration = expectedGeneration,
        desiredGeneration = desiredGeneration,
        configuration = configuration,
    )
    override fun diagnostics(freshProbe: Boolean): IpcResult =
        NativeToolbox.diagnostics(freshProbe = freshProbe)
    override fun featureGet(id: String): IpcResult = NativeToolbox.featureGet(id)
    override fun featureSet(id: String, value: Long): IpcResult = NativeToolbox.featureSet(id, value)
    override fun moduleList(): IpcResult = NativeToolbox.moduleList()
    override fun moduleEnable(id: String): IpcResult = NativeToolbox.moduleEnable(id)
    override fun moduleDisable(id: String): IpcResult = NativeToolbox.moduleDisable(id)
    override fun moduleUninstall(id: String): IpcResult = NativeToolbox.moduleUninstall(id)
    override fun moduleInstall(zipPath: String): IpcResult = NativeToolbox.callAweYukiIpc(
        method = "module.install",
        params = JSONObject().put("zipPath", zipPath).put("path", zipPath),
    )
    override fun moduleAction(id: String): IpcResult = NativeToolbox.moduleAction(id)
    override fun allowlistGet(allow: Boolean): IpcResult = NativeToolbox.allowlistGet(allow)
    override fun resetpropGet(name: String): IpcResult = NativeToolbox.resetpropGet(name)
    override fun resetpropSet(name: String, value: String): IpcResult =
        NativeToolbox.resetpropSet(name, value)
}

interface KsuBackend {
    val kind: KsuBackendKind
    val isIpcActive: Boolean
        get() = kind == KsuBackendKind.AWEYUKI_IPC

    fun isAvailable(): Boolean
    fun getStatusSnapshot(freshProbe: Boolean = false): AweYukiStatusSnapshot?
    fun getFeature(featureId: String): Boolean?
    fun setFeature(featureId: String, enabled: Boolean): Pair<Boolean, String>
    fun listModules(context: Context): List<KsuModuleItem>
    fun setModuleEnabled(id: String, enabled: Boolean): Pair<Boolean, String>
    fun uninstallModule(id: String): Pair<Boolean, String>
    fun undoUninstallModule(id: String): Pair<Boolean, String>
    fun runModuleAction(id: String): Pair<Boolean, String>
    fun installModuleZip(zipPath: String): Pair<Boolean, String>
    fun listSuperuserApps(context: Context): List<KsuSuperuserApp>
    fun isResetpropAvailable(): Boolean
    fun getResetprop(name: String): String?
    fun setResetprop(flags: String, name: String, value: String?): Boolean
    fun probeHelper(): KaoriosHelperControl.HelperProbeSnapshot?
}

internal class AweYukiIpcBackend(
    private val gateway: AweYukiIpcGateway = NativeAweYukiIpcGateway,
    private val fallback: KsuBackend? = null,
) : KsuBackend {
    override val kind: KsuBackendKind = KsuBackendKind.AWEYUKI_IPC

    override fun isAvailable(): Boolean {
        if (!gateway.isAvailable()) return false
        val caps = gateway.getCapabilities()
        return caps.ok
    }

    override fun getStatusSnapshot(freshProbe: Boolean): AweYukiStatusSnapshot? {
        val caps = gateway.getCapabilities()
        if (!caps.ok) return null
        val capsObj = caps.resultObject() ?: JSONObject()
        val statusRes = gateway.getStatus(probe = freshProbe)
        val statusObj = if (statusRes.ok) statusRes.resultObject() else null

        val ops = parseStringArray(capsObj.optJSONArray("supportedOperations"))
        val abis = parseStringArray(capsObj.optJSONArray("supportedAbi"))

        return AweYukiStatusSnapshot(
            apiVersion = capsObj.optInt("apiVersion", IpcResult.API_VERSION_V1),
            helperVersion = capsObj.optString("helperVersion", ""),
            availability = statusObj?.optString("availability", "UNAVAILABLE") ?: "ERROR",
            moduleLoaded = statusObj?.optBoolean("moduleLoaded", false) ?: false,
            processHooked = statusObj?.optBoolean("processHooked", false) ?: false,
            appliedGeneration = statusObj?.optLong("appliedGeneration", 0L) ?: 0L,
            supportedOperations = ops,
            supportedAbi = abis,
            errorCode = statusObj?.optString("errorCode", "")?.takeIf { it.isNotEmpty() }
                ?: statusRes.errorCode,
        )
    }

    override fun getFeature(featureId: String): Boolean? {
        val res = gateway.featureGet(featureId)
        if (!res.ok) {
            return if (res.isUnauthorized || res.isUnavailable) fallback?.getFeature(featureId) else null
        }
        val obj = res.resultObject() ?: return null
        if (obj.has("supported") && !obj.optBoolean("supported", true)) return null
        return when {
            obj.has("value") -> obj.optLong("value", 0L) != 0L
            obj.has("enabled") -> obj.optBoolean("enabled", false)
            else -> null
        }
    }

    override fun setFeature(featureId: String, enabled: Boolean): Pair<Boolean, String> {
        val res = gateway.featureSet(featureId, if (enabled) 1L else 0L)
        if (res.ok) return true to "OK"
        if (res.isUnauthorized || res.isUnavailable) {
            fallback?.let { return it.setFeature(featureId, enabled) }
        }
        return false to formatIpcError(res)
    }

    override fun listModules(context: Context): List<KsuModuleItem> {
        val res = gateway.moduleList()
        if (!res.ok) {
            if (res.isUnauthorized || res.isUnavailable) {
                fallback?.let { return it.listModules(context) }
            }
            return emptyList()
        }
        val arr = res.resultObject()?.optJSONArray("modules") ?: return emptyList()
        return KsuModuleActionHelper.parseModuleListArray(arr).map { parsed ->
            val resolvedBanner = KsuManagerControl.resolveBannerPath(context, parsed.dirId, parsed.banner)
            KsuModuleItem(
                id = parsed.id,
                name = parsed.name,
                version = parsed.version,
                author = parsed.author,
                description = parsed.description,
                enabled = parsed.enabled,
                update = parsed.update,
                remove = parsed.remove,
                hasAction = parsed.hasAction,
                hasWebUi = parsed.hasWebUi,
                banner = resolvedBanner,
                donate = parsed.donate,
                dirId = parsed.dirId,
                rawPropsJson = parsed.rawPropsJson,
            )
        }
    }

    override fun setModuleEnabled(id: String, enabled: Boolean): Pair<Boolean, String> {
        val res = if (enabled) gateway.moduleEnable(id) else gateway.moduleDisable(id)
        if (res.ok) return true to "OK"
        if (res.isUnauthorized || res.isUnavailable) {
            fallback?.let { return it.setModuleEnabled(id, enabled) }
        }
        return false to formatIpcError(res)
    }

    override fun uninstallModule(id: String): Pair<Boolean, String> {
        val res = gateway.moduleUninstall(id)
        if (res.ok) return true to "OK"
        if (res.isUnauthorized || res.isUnavailable) {
            fallback?.let { return it.uninstallModule(id) }
        }
        return false to formatIpcError(res)
    }

    override fun undoUninstallModule(id: String): Pair<Boolean, String> {
        return fallback?.undoUninstallModule(id)
            ?: (false to "undo-uninstall is not exposed over AweYukiSU IPC")
    }

    override fun runModuleAction(id: String): Pair<Boolean, String> {
        val res = gateway.moduleAction(id)
        if (res.ok) {
            val out = res.resultObject()?.optString("output", "").orEmpty()
            return true to out.ifBlank { "OK" }
        }
        if (res.isUnauthorized || res.isUnavailable) {
            fallback?.let { return it.runModuleAction(id) }
        }
        return false to formatIpcError(res)
    }

    override fun installModuleZip(zipPath: String): Pair<Boolean, String> {
        val res = gateway.moduleInstall(zipPath)
        if (res.ok) return true to "Module installed via AweYukiSU IPC"
        if (res.isUnauthorized || res.isUnavailable) {
            fallback?.let { return it.installModuleZip(zipPath) }
        }
        return false to formatIpcError(res)
    }

    override fun listSuperuserApps(context: Context): List<KsuSuperuserApp> {
        val res = gateway.allowlistGet(allow = true)
        if (!res.ok) {
            if (res.isUnauthorized || res.isUnavailable) {
                fallback?.let { return it.listSuperuserApps(context) }
            }
            return emptyList()
        }
        val uidsArray = res.resultObject()?.optJSONArray("uids") ?: JSONArray()
        val grantedUids = HashSet<Int>(uidsArray.length())
        for (i in 0 until uidsArray.length()) {
            grantedUids.add(uidsArray.optInt(i, -1))
        }

        val pm = context.packageManager
        val packages = try {
            pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (_: Throwable) {
            emptyList()
        }
        return packages
            .filter { it.uid >= 10000 }
            .map { app ->
                val pkg = app.packageName
                val label = try {
                    pm.getApplicationLabel(app).toString()
                } catch (_: Throwable) {
                    pkg
                }
                val granted = grantedUids.contains(app.uid)
                KsuSuperuserApp(
                    uid = app.uid,
                    packageName = pkg,
                    label = label,
                    rootGranted = granted,
                    umountEnabled = !granted,
                )
            }
            .sortedWith(compareByDescending<KsuSuperuserApp> { it.rootGranted }.thenBy { it.label.lowercase() })
    }

    override fun isResetpropAvailable(): Boolean {
        val caps = gateway.getCapabilities()
        if (!caps.ok) return fallback?.isResetpropAvailable() ?: false
        val ops = parseStringArray(caps.resultObject()?.optJSONArray("supportedOperations"))
        return ops.isEmpty() || "resetprop.set" in ops || "resetprop.get" in ops
    }

    override fun getResetprop(name: String): String? {
        val res = gateway.resetpropGet(name)
        if (!res.ok) {
            return if (res.isUnauthorized || res.isUnavailable) fallback?.getResetprop(name) else null
        }
        return res.resultObject()?.optString("value", null)
    }

    override fun setResetprop(flags: String, name: String, value: String?): Boolean {
        // IPC resetprop.set handles standard property writes without flags/deletion.
        if (value == null || flags.isNotBlank()) {
            return fallback?.setResetprop(flags, name, value) ?: false
        }
        val res = gateway.resetpropSet(name, value)
        if (res.ok) return true
        if (res.isUnauthorized || res.isUnavailable) {
            return fallback?.setResetprop(flags, name, value) ?: false
        }
        return false
    }

    override fun probeHelper(): KaoriosHelperControl.HelperProbeSnapshot? {
        val snapshot = getStatusSnapshot(freshProbe = true) ?: return null
        val ops = snapshot.supportedOperations.toSet()
        val versionInfo = KaoriosHelperControl.HelperVersionInfo(
            moduleId = "aweyukisu",
            version = snapshot.helperVersion.ifBlank { "ipc-v${snapshot.apiVersion}" },
            protocolVersion = snapshot.apiVersion,
            statusSchemaVersion = snapshot.apiVersion,
            capabilities = KaoriosHelperControl.HelperCapabilities(
                configSet = "applyConfiguration" in ops,
                configValidate = "applyConfiguration" in ops,
                settingsGlobalSync = "applyConfiguration" in ops,
                deviceVerification = "diagnostics" in ops,
            ),
        )
        val statusInfo = KaoriosHelperControl.HelperStatusInfo(
            schemaVersion = snapshot.apiVersion,
            moduleId = "aweyukisu",
            moduleVersion = snapshot.helperVersion.ifBlank { "ipc-v${snapshot.apiVersion}" },
            moduleActive = snapshot.isReady,
            engines = emptyMap(),
        )
        return KaoriosHelperControl.HelperProbeSnapshot(
            rootAvailable = true,
            installed = snapshot.moduleLoaded || snapshot.helperVersion.isNotBlank(),
            versionInfo = versionInfo,
            statusInfo = statusInfo,
            error = snapshot.errorCode,
        )
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    private fun formatIpcError(res: IpcResult): String {
        val code = res.errorCode ?: IpcResult.ERROR_INTERNAL_ERROR
        val msg = res.errorMessage?.takeIf { it.isNotBlank() } ?: "IPC call failed"
        return "$code: $msg"
    }
}

internal class LegacySuBackend : KsuBackend {
    override val kind: KsuBackendKind = KsuBackendKind.LEGACY_SU

    private fun runSuOutput(cmd: String): Pair<Int, String> {
        val res = KsuManagerControl.execSuDetailed(cmd, globalMnt = true)
        val out = listOf(res.stdout, res.stderr).filter { it.isNotBlank() }.joinToString("\n")
        return res.exitCode to out
    }

    private fun ksudBin(): String = KsuModuleActionHelper.buildKsudResolveSnippet()

    override fun isAvailable(): Boolean {
        val (code, out) = runSuOutput("{ [ -x /data/adb/ksu/bin/ksud ] || [ -x /data/adb/ksud ] || command -v ksud >/dev/null 2>&1; } && echo OK")
        return code == 0 && out.contains("OK")
    }

    override fun getStatusSnapshot(freshProbe: Boolean): AweYukiStatusSnapshot? = null

    override fun getFeature(featureId: String): Boolean? {
        val (code, out) = runSuOutput("${ksudBin()}; \"\$KSUD\" feature get $featureId 2>&1")
        if (code != 0) return null
        val lower = out.lowercase()
        return when {
            lower.contains("enabled") || lower.contains(": 1") || lower.endsWith("=1") || lower == "1" -> true
            lower.contains("disabled") || lower.contains(": 0") || lower.endsWith("=0") || lower == "0" -> false
            else -> null
        }
    }

    override fun setFeature(featureId: String, enabled: Boolean): Pair<Boolean, String> {
        val v = if (enabled) "1" else "0"
        val (code, out) = runSuOutput("${ksudBin()}; \"\$KSUD\" feature set $featureId $v && \"\$KSUD\" feature save")
        return (code == 0) to out
    }

    override fun listModules(context: Context): List<KsuModuleItem> {
        val (code, out) = runSuOutput("${ksudBin()}; [ -n \"\$KSUD\" ] && \"\$KSUD\" module list 2>/dev/null")
        if (code != 0 || out.isBlank()) return emptyList()
        return KsuModuleActionHelper.parseModuleListJson(out).map { parsed ->
            var rawBanner = parsed.banner
            var rawDonate = parsed.donate
            if ((rawBanner.isEmpty() || rawDonate.isEmpty()) && KsuModuleActionHelper.validateModuleDirId(parsed.dirId)) {
                val propPath = KsuModuleActionHelper.shellSingleQuote("/data/adb/modules/${parsed.dirId}/module.prop")
                val (_, propOut) = runSuOutput("grep -E '^(banner|donate)=' $propPath 2>/dev/null || true")
                propOut.lines().forEach { line ->
                    when {
                        line.startsWith("banner=") && rawBanner.isEmpty() ->
                            rawBanner = line.removePrefix("banner=").trim()
                        line.startsWith("donate=") && rawDonate.isEmpty() ->
                            rawDonate = line.removePrefix("donate=").trim()
                    }
                }
            }
            val resolvedBanner = KsuManagerControl.resolveBannerPath(context, parsed.dirId, rawBanner)
            KsuModuleItem(
                id = parsed.id,
                name = parsed.name,
                version = parsed.version,
                author = parsed.author,
                description = parsed.description,
                enabled = parsed.enabled,
                update = parsed.update,
                remove = parsed.remove,
                hasAction = parsed.hasAction,
                hasWebUi = parsed.hasWebUi,
                banner = resolvedBanner,
                donate = rawDonate,
                dirId = parsed.dirId,
                rawPropsJson = parsed.rawPropsJson,
            )
        }
    }

    override fun setModuleEnabled(id: String, enabled: Boolean): Pair<Boolean, String> {
        val sub = if (enabled) "enable" else "disable"
        val (code, out) = runSuOutput("${ksudBin()}; \"\$KSUD\" module $sub '$id'")
        return (code == 0) to out
    }

    override fun uninstallModule(id: String): Pair<Boolean, String> {
        val (code, out) = runSuOutput("${ksudBin()}; \"\$KSUD\" module uninstall '$id'")
        return (code == 0) to out
    }

    override fun undoUninstallModule(id: String): Pair<Boolean, String> {
        val (code, out) = runSuOutput("${ksudBin()}; \"\$KSUD\" module undo-uninstall '$id'")
        return (code == 0) to out
    }

    override fun runModuleAction(id: String): Pair<Boolean, String> {
        val (code, out) = runSuOutput("${ksudBin()}; \"\$KSUD\" module action '$id'")
        return (code == 0) to out
    }

    override fun installModuleZip(zipPath: String): Pair<Boolean, String> {
        val escaped = zipPath.replace("'", "'\\''")
        val (code, out) = runSuOutput(
            """
            if command -v magisk >/dev/null 2>&1; then
                magisk --install-module '$escaped'
            elif [ -x /data/adb/ksu/bin/ksud ]; then
                /data/adb/ksu/bin/ksud module install '$escaped'
            elif command -v ksud >/dev/null 2>&1; then
                ksud module install '$escaped'
            elif command -v apm >/dev/null 2>&1; then
                apm module install '$escaped'
            elif [ -x /data/adb/ap/bin/apm ]; then
                /data/adb/ap/bin/apm module install '$escaped'
            else
                echo "No supported root module installer found"
                exit 1
            fi
            """.trimIndent()
        )
        return (code == 0) to out
    }

    override fun listSuperuserApps(context: Context): List<KsuSuperuserApp> {
        val pm = context.packageManager
        val (_, allowOut) = runSuOutput("ls /data/adb/ksu/profile/ 2>/dev/null; echo ===ALLOW===; cat /data/adb/ksu/.allowlist 2>/dev/null | strings 2>/dev/null || true")
        val profileFiles = allowOut.substringBefore("===ALLOW===").lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val rawText = allowOut.substringAfter("===ALLOW===", "")

        val packages = try {
            pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (_: Throwable) {
            emptyList()
        }
        return packages
            .filter { it.uid >= 10000 }
            .map { app ->
                val pkg = app.packageName
                val label = try {
                    pm.getApplicationLabel(app).toString()
                } catch (_: Throwable) {
                    pkg
                }
                val hasProfile = profileFiles.contains(pkg) || rawText.contains(pkg)
                KsuSuperuserApp(
                    uid = app.uid,
                    packageName = pkg,
                    label = label,
                    rootGranted = hasProfile,
                    umountEnabled = !hasProfile,
                )
            }
            .sortedWith(compareByDescending<KsuSuperuserApp> { it.rootGranted }.thenBy { it.label.lowercase() })
    }

    override fun isResetpropAvailable(): Boolean = findResetpropBinary() != null

    override fun getResetprop(name: String): String? {
        val bin = findResetpropBinary() ?: return null
        val (code, out) = runSuOutput("${SystemManager.shellSingleQuote(bin)} ${SystemManager.shellSingleQuote(name)}")
        return if (code == 0) out else null
    }

    override fun setResetprop(flags: String, name: String, value: String?): Boolean {
        val bin = findResetpropBinary() ?: return false
        val valueArg = if (value != null) " ${SystemManager.shellSingleQuote(value)}" else ""
        val flagArg = flags.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { SystemManager.shellSingleQuote(it) }
            .let { if (it.isEmpty()) "" else " $it" }
        val (code, _) = runSuOutput("${SystemManager.shellSingleQuote(bin)}$flagArg ${SystemManager.shellSingleQuote(name)}$valueArg")
        return code == 0
    }

    override fun probeHelper(): KaoriosHelperControl.HelperProbeSnapshot? = null

    private fun findResetpropBinary(): String? {
        for (path in listOf(
            "/data/adb/ksu/bin/resetprop",
            "/data/adb/ksu/bin/resetprop_x",
            "/system/xbin/resetprop",
            "/system/bin/resetprop",
        )) {
            if (File(path).exists()) return path
        }
        val (code, out) = runSuOutput("which resetprop 2>/dev/null")
        if (code == 0 && out.isNotBlank() && !out.contains("not found")) {
            return out.trim()
        }
        return null
    }
}

internal object KsuBackendResolver {
    fun resolve(
        gateway: AweYukiIpcGateway = NativeAweYukiIpcGateway,
        legacyBackend: KsuBackend = LegacySuBackend(),
    ): KsuBackend {
        val ipcAvailable = try {
            gateway.isAvailable() && gateway.getCapabilities().ok
        } catch (_: Throwable) {
            false
        }
        return if (ipcAvailable) {
            AweYukiIpcBackend(gateway = gateway, fallback = legacyBackend)
        } else {
            legacyBackend
        }
    }
}
