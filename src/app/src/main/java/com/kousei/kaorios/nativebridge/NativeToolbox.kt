package com.kousei.kaorios.nativebridge

import org.json.JSONObject

/** Structured result envelope returned by AweYukiSU `ksud` IPC calls. */
data class IpcResult(
    val id: String,
    val ok: Boolean,
    val resultJson: String? = null,
    val errorCode: String? = null,
    val errorNumericCode: Int? = null,
    val errorMessage: String? = null,
) {
    val isUnauthorized: Boolean
        get() = errorCode == ERROR_UNAUTHORIZED

    val isUnsupportedVersion: Boolean
        get() = errorCode == ERROR_UNSUPPORTED_VERSION

    val isStaleGeneration: Boolean
        get() = errorCode == ERROR_STALE_GENERATION

    val isUnavailable: Boolean
        get() = errorCode == ERROR_UNAVAILABLE || errorCode == ERROR_TIMEOUT

    fun resultObject(): JSONObject? =
        resultJson?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()
        }

    companion object {
        const val DEFAULT_SOCKET_PATH = "/dev/socket/aweyuki_ipc"
        const val API_VERSION_V1 = 1

        const val ERROR_UNAUTHORIZED = "UNAUTHORIZED"
        const val ERROR_UNSUPPORTED_VERSION = "UNSUPPORTED_VERSION"
        const val ERROR_STALE_GENERATION = "STALE_GENERATION"
        const val ERROR_NOT_FOUND = "NOT_FOUND"
        const val ERROR_PERMISSION_DENIED = "PERMISSION_DENIED"
        const val ERROR_INVALID_PARAMS = "INVALID_PARAMS"
        const val ERROR_INTERNAL_ERROR = "INTERNAL_ERROR"
        const val ERROR_UNAVAILABLE = "UNAVAILABLE"
        const val ERROR_TIMEOUT = "TIMEOUT"
        const val ERROR_PROTOCOL_ERROR = "PROTOCOL_ERROR"

        fun unavailable(message: String, id: String = ""): IpcResult = IpcResult(
            id = id,
            ok = false,
            errorCode = ERROR_UNAVAILABLE,
            errorNumericCode = -32010,
            errorMessage = message,
        )

        fun parseEnvelope(rawJson: String): IpcResult {
            return try {
                val root = JSONObject(rawJson)
                val id = root.optString("id", "")
                val ok = root.optBoolean("ok", false)
                if (ok) {
                    val resultVal = root.opt("result")
                    val resultJson = if (resultVal == null || resultVal === JSONObject.NULL) {
                        null
                    } else {
                        resultVal.toString()
                    }
                    IpcResult(id = id, ok = true, resultJson = resultJson)
                } else {
                    val err = root.optJSONObject("error")
                    IpcResult(
                        id = id,
                        ok = false,
                        errorCode = err?.optString("code", ERROR_INTERNAL_ERROR) ?: ERROR_INTERNAL_ERROR,
                        errorNumericCode = if (err != null && err.has("numericCode")) err.optInt("numericCode") else null,
                        errorMessage = err?.optString("message", "IPC request failed") ?: "IPC request failed",
                    )
                }
            } catch (t: Throwable) {
                IpcResult(
                    id = "",
                    ok = false,
                    errorCode = ERROR_PROTOCOL_ERROR,
                    errorNumericCode = -32012,
                    errorMessage = t.message ?: "Malformed IPC response envelope",
                )
            }
        }
    }
}

/** JNI-only implementation details kept out of classes.dex as much as practical. */
object NativeToolbox {
    init {
        // Host-JVM unit tests run without the Android native library, so a
        // failed load downgrades every entry point to the pure-Kotlin
        // fallbacks in the callers instead of crashing class initialization.
        try {
            System.loadLibrary("kaorios_toolbox")
        } catch (_: UnsatisfiedLinkError) {
            // Intentionally ignored; callers catch UnsatisfiedLinkError.
        } catch (_: SecurityException) {
            // Intentionally ignored; callers catch UnsatisfiedLinkError.
        }
    }

    external fun shQuote(value: String): String
    external fun isValidPackageName(value: String?): Boolean
    external fun formatSecurityPatch(raw: String?, mode: Int): String
    external fun parseAttestationData(extension: ByteArray): Array<String>?
    external fun parseSettingBoolean(value: String?, defaultValue: Boolean): Boolean
    external fun needsSettingBooleanDefault(value: String?): Boolean
    external fun applyAllMode(value: String?): Int
    external fun isJsonObject(value: String): Boolean

    external fun aweyukiIpcCall(
        socketPath: String?,
        method: String,
        apiVersion: Int,
        paramsJson: String?,
        requestId: String?,
    ): String

    external fun aweyukiIpcProbe(socketPath: String?): Boolean
    external fun aweyukiDefaultSocketPath(): String

    fun defaultAweYukiSocketPath(): String = try {
        aweyukiDefaultSocketPath().ifBlank { IpcResult.DEFAULT_SOCKET_PATH }
    } catch (_: UnsatisfiedLinkError) {
        IpcResult.DEFAULT_SOCKET_PATH
    }

    fun isAweYukiIpcAvailable(socketPath: String? = null): Boolean = try {
        aweyukiIpcProbe(socketPath)
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    fun callAweYukiIpc(
        method: String,
        params: JSONObject = JSONObject(),
        apiVersion: Int = IpcResult.API_VERSION_V1,
        requestId: String? = null,
        socketPath: String? = null,
    ): IpcResult = try {
        val raw = aweyukiIpcCall(
            socketPath = socketPath,
            method = method,
            apiVersion = apiVersion,
            paramsJson = params.toString(),
            requestId = requestId,
        )
        IpcResult.parseEnvelope(raw)
    } catch (e: UnsatisfiedLinkError) {
        IpcResult.unavailable(e.message ?: "Native library not loaded", requestId.orEmpty())
    }

    // HELPER_API_CONTRACT.md v1 methods

    fun getCapabilities(
        apiVersion: Int = IpcResult.API_VERSION_V1,
        socketPath: String? = null,
    ): IpcResult = callAweYukiIpc(
        method = "getCapabilities",
        apiVersion = apiVersion,
        socketPath = socketPath,
    )

    fun getStatus(
        probe: Boolean = false,
        socketPath: String? = null,
    ): IpcResult = callAweYukiIpc(
        method = "getStatus",
        params = JSONObject().put("probe", probe),
        socketPath = socketPath,
    )

    fun applyConfiguration(
        requestId: String,
        expectedGeneration: Long,
        desiredGeneration: Long,
        configuration: JSONObject,
        apiVersion: Int = IpcResult.API_VERSION_V1,
        socketPath: String? = null,
    ): IpcResult = callAweYukiIpc(
        method = "applyConfiguration",
        params = JSONObject()
            .put("requestId", requestId)
            .put("expectedGeneration", expectedGeneration)
            .put("desiredGeneration", desiredGeneration)
            .put("configuration", configuration),
        apiVersion = apiVersion,
        requestId = requestId,
        socketPath = socketPath,
    )

    fun diagnostics(
        freshProbe: Boolean = false,
        socketPath: String? = null,
    ): IpcResult = callAweYukiIpc(
        method = "diagnostics",
        params = JSONObject().put("freshProbe", freshProbe),
        socketPath = socketPath,
    )

    // Typed KSU RPCs

    fun featureGet(id: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "feature.get",
        params = JSONObject().put("id", id),
        socketPath = socketPath,
    )

    fun featureSet(id: String, value: Long, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "feature.set",
        params = JSONObject().put("id", id).put("value", value),
        socketPath = socketPath,
    )

    fun featureList(socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "feature.list",
        socketPath = socketPath,
    )

    fun moduleList(socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "module.list",
        socketPath = socketPath,
    )

    fun moduleEnable(id: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "module.enable",
        params = JSONObject().put("id", id),
        socketPath = socketPath,
    )

    fun moduleDisable(id: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "module.disable",
        params = JSONObject().put("id", id),
        socketPath = socketPath,
    )

    fun moduleUninstall(id: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "module.uninstall",
        params = JSONObject().put("id", id),
        socketPath = socketPath,
    )

    fun moduleInstall(zipPath: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "module.install",
        params = JSONObject().put("zipPath", zipPath),
        socketPath = socketPath,
    )

    fun moduleAction(id: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "module.action",
        params = JSONObject().put("id", id),
        socketPath = socketPath,
    )

    fun profileGet(kind: String, id: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "profile.get",
        params = JSONObject().put("kind", kind).put("id", id),
        socketPath = socketPath,
    )

    fun profileSet(
        kind: String,
        id: String,
        content: String,
        socketPath: String? = null,
    ): IpcResult = callAweYukiIpc(
        method = "profile.set",
        params = JSONObject().put("kind", kind).put("id", id).put("content", content),
        socketPath = socketPath,
    )

    fun profileListTemplates(socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "profile.listTemplates",
        socketPath = socketPath,
    )

    fun profileDeleteTemplate(id: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "profile.deleteTemplate",
        params = JSONObject().put("id", id),
        socketPath = socketPath,
    )

    fun allowlistGet(allow: Boolean = true, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "allowlist.get",
        params = JSONObject().put("allow", allow),
        socketPath = socketPath,
    )

    fun umountList(socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "umount.list",
        socketPath = socketPath,
    )

    fun umountAdd(path: String, flags: Int = 0, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "umount.add",
        params = JSONObject().put("path", path).put("flags", flags),
        socketPath = socketPath,
    )

    fun umountDel(path: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "umount.del",
        params = JSONObject().put("path", path),
        socketPath = socketPath,
    )

    fun resetpropGet(name: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "resetprop.get",
        params = JSONObject().put("name", name),
        socketPath = socketPath,
    )

    fun resetpropSet(name: String, value: String, socketPath: String? = null): IpcResult = callAweYukiIpc(
        method = "resetprop.set",
        params = JSONObject().put("name", name).put("value", value),
        socketPath = socketPath,
    )
}
