package com.kousei.kaorios.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume

/** Only allowlisted/redacted diagnostics are retained, never the decoded payload. */
data class PlayIntegrityResult(
    val basicIntegrity: Boolean = false,
    val deviceIntegrity: Boolean = false,
    val strongIntegrity: Boolean = false,
    val summaryJson: String? = null,
    val error: String? = null,
    val detailsJson: String? = null,
    val httpStatus: Int? = null,
    val contentType: String? = null,
    val category: String? = null
)

internal object PlayIntegrityVerdictParser {
    const val MAX_BYTES = 65536
    private const val REDACTED = "[redacted]"
    private val deviceVerdicts = setOf("MEETS_BASIC_INTEGRITY", "MEETS_DEVICE_INTEGRITY", "MEETS_STRONG_INTEGRITY", "MEETS_VIRTUAL_INTEGRITY")
    private val enums = mapOf(
        "deviceIntegrity.deviceRecognitionVerdict" to deviceVerdicts,
        "appIntegrity.appRecognitionVerdict" to setOf("PLAY_RECOGNIZED", "UNRECOGNIZED_VERSION", "UNEVALUATED"),
        "accountDetails.appLicensingVerdict" to setOf("LICENSED", "UNLICENSED", "UNEVALUATED"),
        "environmentDetails.playProtectVerdict" to setOf("NO_ISSUES", "NO_DATA", "POSSIBLE_RISK", "MEDIUM_RISK", "HIGH_RISK", "UNEVALUATED"),
        "environmentDetails.appAccessRiskVerdict.appsDetected" to setOf("KNOWN_INSTALLED", "KNOWN_CAPTURING", "KNOWN_CONTROLLING", "KNOWN_OVERLAYS", "UNKNOWN_INSTALLED", "UNKNOWN_CAPTURING", "UNKNOWN_CONTROLLING", "UNKNOWN_OVERLAYS"),
        "deviceIntegrity.recentDeviceActivity.deviceActivityLevel" to setOf("LEVEL_1", "LEVEL_2", "LEVEL_3", "LEVEL_4", "UNEVALUATED")
    )
    private val fields = setOf("requestDetails", "appIntegrity", "deviceIntegrity", "accountDetails", "environmentDetails",
        "requestPackageName", "nonce", "timestampMillis", "requestHash", "appRecognitionVerdict", "packageName", "certificateSha256Digest", "versionCode",
        "deviceRecognitionVerdict", "deviceAttributes", "sdkVersion", "recentDeviceActivity", "deviceActivityLevel", "appLicensingVerdict",
        "playProtectVerdict", "appAccessRiskVerdict", "appsDetected")

    private fun sanitize(value: Any?, path: String = ""): Any = when (value) {
        is JSONObject -> JSONObject().also { out ->
            var unknown = false
            value.keys().forEach { key ->
                val next = if (path.isEmpty()) key else "$path.$key"
                if (key in fields) out.put(key, sanitize(value.opt(key), next)) else unknown = true
            }
            if (unknown) out.put("[redacted fields]", REDACTED)
        }
        is org.json.JSONArray -> if (path in setOf("deviceIntegrity.deviceRecognitionVerdict", "environmentDetails.appAccessRiskVerdict.appsDetected")) {
            org.json.JSONArray().also { out ->
                for (i in 0 until value.length()) {
                    val item = value.opt(i)
                    out.put(if (item is String && item in enums[path].orEmpty()) item else REDACTED)
                }
            }
        } else REDACTED
        else -> when {
            value is String && value in enums[path].orEmpty() -> value
            path == "deviceIntegrity.deviceAttributes.sdkVersion" && value is Int && value in 1..100 -> value
            path == "appIntegrity.versionCode" && value is String && value.matches(Regex("[0-9]{1,12}")) -> value
            path in setOf("requestDetails.requestPackageName", "appIntegrity.packageName") && value is String && value.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) -> value
            else -> REDACTED
        }
    }

    // Bound nesting before JSONTokener can recurse; strings/escapes do not count as structure.
    private fun withinLimits(body: String): Boolean {
        if (body.length > MAX_BYTES || body.toByteArray(Charsets.UTF_8).size > MAX_BYTES) return false
        var depth = 0
        var nodes = 0
        var quoted = false
        var escaped = false
        for (c in body) {
            if (quoted) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{', '[' -> { depth++; nodes++; if (depth > 16 || nodes > 512) return false }
                '}', ']' -> depth--
                ',', ':' -> { nodes++; if (nodes > 512) return false }
            }
        }
        return true
    }

    fun parse(body: String): PlayIntegrityResult {
        if (!withinLimits(body)) return PlayIntegrityResult(error = "Decode server response exceeds diagnostic limits.", category = "limit")
        return parseBounded(body)
    }

    private fun parseBounded(body: String): PlayIntegrityResult { return try {
        val input = org.json.JSONTokener(body)
        val root = input.nextValue() as? JSONObject ?: error("Expected object")
        require(input.nextClean() == '\u0000')
        val payload = if (root.has("tokenPayloadExternal")) {
            root.getJSONObject("tokenPayloadExternal")
        } else root
        val errorEnvelope = listOf(root, payload).firstOrNull { it.has("error") && !it.isNull("error") }
        if (errorEnvelope != null) {
            val serverError = errorEnvelope.opt("error")
            val message = if (serverError is JSONObject) serverError.opt("message") else serverError
            val known = message == "Google API Error:\nApp is not found."
            val safeMessage = if (known) "App is not found. Check the configured Cloud project and app registration." else "Decode server returned an error."
            return PlayIntegrityResult(error = safeMessage, category = if (known) "app_not_found" else "server_error",
                detailsJson = JSONObject().put("error", safeMessage).toString(2))
        }
        val sections = JSONObject()
        for (section in listOf("requestDetails", "appIntegrity", "deviceIntegrity", "accountDetails", "environmentDetails")) {
            if (payload.has(section)) sections.put(section, sanitize(payload.opt(section), section))
        }
        val details = sections.toString(2)
        require(details.length <= 32768)
        try {
        val verdicts = payload.getJSONObject("deviceIntegrity").getJSONArray("deviceRecognitionVerdict")
        val allowed = setOf("MEETS_BASIC_INTEGRITY", "MEETS_DEVICE_INTEGRITY", "MEETS_STRONG_INTEGRITY", "MEETS_VIRTUAL_INTEGRITY")
        val values = (0 until verdicts.length()).map { index ->
            val value = verdicts.get(index)
            require(value is String && value in allowed)
            value
        }
        val summary = JSONObject().put("deviceIntegrity", JSONObject().put("deviceRecognitionVerdict", org.json.JSONArray(values)))
        PlayIntegrityResult(
            basicIntegrity = "MEETS_BASIC_INTEGRITY" in values,
            deviceIntegrity = "MEETS_DEVICE_INTEGRITY" in values,
            strongIntegrity = "MEETS_STRONG_INTEGRITY" in values,
            summaryJson = summary.toString(2), detailsJson = details, category = "verdict"
        )
        } catch (_: Exception) {
            PlayIntegrityResult(error = "Decode server returned an invalid integrity verdict.", detailsJson = details, category = "schema")
        }
    } catch (_: Exception) {
        PlayIntegrityResult(error = "Decode server returned an invalid integrity verdict.", category = "malformed")
    }
    }
}

internal object PlayIntegrityTransport {
    fun normalizeEndpoint(raw: String): String {
        val input = raw.trim()
        require(input.isNotEmpty())
        val url = (if ("://" in input) input else "https://$input").toHttpUrl()
        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null)
        return url.newBuilder().apply {
            if (url.encodedPath == "/") encodedPath("/api/check")
        }.build().toString()
    }

    fun request(endpoint: String, token: String, project: Long, packageName: String): Request = Request.Builder()
        .url(normalizeEndpoint(endpoint))
        .header("User-Agent", "KaoriosToolbox/1.0")
        .post(JSONObject().put("token", token).put("integrityToken", token)
            .put("packageName", packageName).put("cloudProjectNumber", project)
            .toString().toRequestBody("application/json".toMediaType()))
        .build()

    fun classify(status: Int, body: String, contentType: String? = null): PlayIntegrityResult {
        val parsed = PlayIntegrityVerdictParser.parse(body)
        val type = when (contentType?.substringBefore(';')?.trim()?.lowercase()) {
            "application/json" -> "application/json"
            "text/html" -> "text/html"
            "text/plain" -> "text/plain"
            null -> null
            else -> "other"
        }
        return if (status in 200..299) parsed.copy(httpStatus = status, contentType = type)
        else PlayIntegrityResult(error = if (parsed.category in setOf("app_not_found", "server_error")) parsed.error
            else "Decode server request failed (HTTP $status).", detailsJson = parsed.detailsJson,
            category = if (parsed.category == "verdict") "http_error" else parsed.category, httpStatus = status, contentType = type)
    }

    suspend fun decode(client: OkHttpClient, request: Request): PlayIntegrityResult = suspendCancellableCoroutine { continuation ->
        // Never allow a caller-supplied client to forward a token across a redirect.
        val call = client.newBuilder().followRedirects(false).followSslRedirects(false).build().newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resume(PlayIntegrityResult(error = "Unable to contact decode server."))
            }
            override fun onResponse(call: Call, response: Response) {
                val result = response.use {
                    try {
                        val source = it.body.source()
                        val bytes = source.readByteArray((PlayIntegrityVerdictParser.MAX_BYTES + 1).toLong().let { limit ->
                            // request fills at most the limit, including for chunked/unknown-length bodies.
                            source.request(limit)
                            minOf(limit, source.buffer.size)
                        })
                        val body = if (bytes.size > PlayIntegrityVerdictParser.MAX_BYTES) " ".repeat(PlayIntegrityVerdictParser.MAX_BYTES + 1)
                            else bytes.toString(Charsets.UTF_8)
                        classify(it.code, body, it.header("Content-Type"))
                    } catch (_: IOException) {
                        PlayIntegrityResult(error = "Unable to read decode server response.")
                    }
                }
                continuation.resume(result)
            }
        })
    }
}

/** Generation checks make late completions harmless after reruns or configuration edits. */
internal data class PlayIntegrityCheckState(
    val generation: Long = 0,
    val loading: Boolean = false,
    val result: PlayIntegrityResult? = null
) {
    fun reset() = PlayIntegrityCheckState(generation + 1)
    fun start() = PlayIntegrityCheckState(generation + 1, loading = true)
    fun finish(requestGeneration: Long) =
        if (generation == requestGeneration && loading) reset() else this
    fun complete(requestGeneration: Long, value: PlayIntegrityResult) =
        if (loading && generation == requestGeneration) copy(loading = false, result = value) else this
}
