package com.kousei.kaorios.system

import org.json.JSONArray
import org.json.JSONObject

internal data class ParsedKsuModule(
    val id: String,
    val dirId: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val enabled: Boolean,
    val update: Boolean,
    val remove: Boolean,
    val hasAction: Boolean,
    val hasWebUi: Boolean,
    val banner: String,
    val donate: String,
    val rawPropsJson: String
)

internal object KsuModuleActionHelper {

    private val ENV_NAME_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
    private val BARE_DOMAIN_REGEX = Regex("^[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/.*|\\?.*)?$")
    private val EXPLICIT_HTTP_REGEX = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
    private val EXPLICIT_TG_REGEX = Regex("^tg://\\S+$", RegexOption.IGNORE_CASE)
    private val EXPLICIT_MAILTO_REGEX = Regex("^mailto:[^\\s@]+@[^\\s@]+\\.[^\\s@]+$", RegexOption.IGNORE_CASE)

    fun getBooleanCompat(obj: JSONObject, key: String, default: Boolean = false): Boolean {
        if (!obj.has(key) || obj.isNull(key)) return default
        return when (val value = obj.opt(key)) {
            null -> default
            is Boolean -> value
            is String -> value.equals("true", ignoreCase = true) || value.trim() == "1"
            is Number -> value.toInt() != 0
            else -> default
        }
    }

    private fun optStringCompat(obj: JSONObject, key: String, default: String = ""): String {
        if (!obj.has(key) || obj.isNull(key)) return default
        return obj.optString(key, default)
    }

    fun parseModuleListArray(arr: JSONArray): List<ParsedKsuModule> {
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = optStringCompat(obj, "id").trim()
                if (id.isEmpty()) continue
                val dirId = optStringCompat(obj, "dir_id").trim().ifEmpty { id }
                val hasAction = if (obj.has("action")) {
                    getBooleanCompat(obj, "action", false)
                } else {
                    getBooleanCompat(obj, "hasAction", false)
                }
                val hasWeb = if (obj.has("web")) {
                    getBooleanCompat(obj, "web", false)
                } else {
                    getBooleanCompat(obj, "hasWebUi", false)
                }
                add(
                    ParsedKsuModule(
                        id = id,
                        dirId = dirId,
                        name = optStringCompat(obj, "name", id).ifBlank { id },
                        version = optStringCompat(obj, "version"),
                        author = optStringCompat(obj, "author"),
                        description = optStringCompat(obj, "description"),
                        enabled = getBooleanCompat(obj, "enabled", true),
                        update = getBooleanCompat(obj, "update", false),
                        remove = getBooleanCompat(obj, "remove", false),
                        hasAction = hasAction,
                        hasWebUi = hasWeb,
                        banner = optStringCompat(obj, "banner").trim(),
                        donate = optStringCompat(obj, "donate").trim(),
                        rawPropsJson = obj.toString()
                    )
                )
            }
        }
    }

    fun parseModuleListJson(rawOutput: String): List<ParsedKsuModule> {
        val jsonStart = rawOutput.indexOf('[')
        if (jsonStart < 0) return emptyList()
        return try {
            val arr = JSONArray(rawOutput.substring(jsonStart))
            parseModuleListArray(arr)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun validateModuleDirId(id: String): Boolean {
        if (id.isBlank() || id == "." || id == "..") return false
        return id.none { it == '/' || it == '\\' || it == '\u0000' }
    }

    fun shellSingleQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    fun buildKsudResolveSnippet(): String =
        "KSUD=\"\"; " +
            "if [ -x /data/adb/ksu/bin/ksud ]; then KSUD=/data/adb/ksu/bin/ksud; " +
            "elif [ -x /data/adb/ksud ]; then KSUD=/data/adb/ksud; " +
            "elif command -v ksud >/dev/null 2>&1; then KSUD=\$(command -v ksud); fi"

    fun buildModuleActionShellCommand(moduleDirId: String): String {
        require(validateModuleDirId(moduleDirId)) { "Invalid module dirId" }
        val quotedId = shellSingleQuote(moduleDirId)
        val modDirPath = "/data/adb/modules/$moduleDirId"
        val quotedModDir = shellSingleQuote(modDirPath)
        val quotedScript = shellSingleQuote("$modDirPath/action.sh")
        return "${buildKsudResolveSnippet()}; " +
            "if [ -n \"\$KSUD\" ]; then \"\$KSUD\" module action $quotedId; " +
            "elif [ -f $quotedScript ]; then MODDIR=$quotedModDir KSU=true sh $quotedScript; " +
            "else echo \"ksud and action.sh not found for $moduleDirId\" >&2; exit 127; fi"
    }

    fun buildShellCommandWithOptions(
        command: String,
        argsJson: String? = null,
        optionsJson: String? = null
    ): String {
        val sb = StringBuilder()
        if (!optionsJson.isNullOrBlank()) {
            try {
                val opts = JSONObject(optionsJson)
                val cwd = optStringCompat(opts, "cwd").trim()
                if (cwd.isNotEmpty()) {
                    sb.append("cd ").append(shellSingleQuote(cwd)).append(" && ")
                }
                val env = opts.optJSONObject("env")
                if (env != null) {
                    val keys = env.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (!ENV_NAME_REGEX.matches(key) || env.isNull(key)) continue
                        val rawVal = env.opt(key)?.toString() ?: continue
                        sb.append("export ").append(key).append("=").append(shellSingleQuote(rawVal)).append("; ")
                    }
                }
            } catch (_: Throwable) {
                // Ignore invalid options JSON conservatively
            }
        }
        sb.append(command)
        if (!argsJson.isNullOrBlank()) {
            try {
                val arr = JSONArray(argsJson)
                for (i in 0 until arr.length()) {
                    val arg = arr.opt(i)?.toString() ?: continue
                    sb.append(" ").append(shellSingleQuote(arg))
                }
            } catch (_: Throwable) {
                // Ignore invalid args array conservatively
            }
        }
        return sb.toString()
    }

    fun normalizeDonateUrl(raw: String): String? {
        val cleaned = raw.trim().trim('"', '\'').trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.any { it.isWhitespace() || it.isISOControl() }) return null

        val lower = cleaned.lowercase()
        val forbidden = listOf("javascript:", "file:", "content:", "data:", "vbscript:", "about:")
        if (forbidden.any { lower.startsWith(it) }) return null

        return when {
            lower.startsWith("https://") && EXPLICIT_HTTP_REGEX.matches(cleaned) ->
                "https://" + cleaned.substring(8)
            lower.startsWith("http://") && EXPLICIT_HTTP_REGEX.matches(cleaned) ->
                "http://" + cleaned.substring(7)
            lower.startsWith("tg://") && EXPLICIT_TG_REGEX.matches(cleaned) ->
                "tg://" + cleaned.substring(5)
            lower.startsWith("mailto:") && EXPLICIT_MAILTO_REGEX.matches(cleaned) ->
                "mailto:" + cleaned.substring(7)
            !cleaned.contains("://") && !cleaned.contains(':') && BARE_DOMAIN_REGEX.matches(cleaned) ->
                "https://$cleaned"
            else -> null
        }
    }

    fun guessWebUiMimeType(fileName: String?): String {
        if (fileName.isNullOrBlank()) return "text/plain"
        val cleanName = fileName.substringBefore('?').substringBefore('#')
        val dot = cleanName.lastIndexOf('.')
        if (dot < 0 || dot == cleanName.lastIndex) return "text/plain"
        return when (cleanName.substring(dot + 1).lowercase()) {
            "html", "htm", "shtml", "shtm", "ehtml" -> "text/html"
            "js", "mjs" -> "application/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "svg", "svgz" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg", "jfif", "pjpeg", "pjp" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "apng" -> "image/apng"
            "ico" -> "image/x-icon"
            "bmp" -> "image/bmp"
            "tiff", "tif" -> "image/tiff"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "wasm" -> "application/wasm"
            "xml" -> "text/xml"
            "mp3" -> "audio/mpeg"
            "ogg", "oga", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "m4a" -> "audio/x-m4a"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "ogv", "ogm" -> "video/ogg"
            "mpg", "mpeg" -> "video/mpeg"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "gz", "tgz" -> "application/gzip"
            "txt", "md", "log" -> "text/plain"
            else -> "text/plain"
        }
    }

    fun isTextMimeType(mimeType: String): Boolean {
        return mimeType.startsWith("text/") ||
            mimeType == "application/javascript" ||
            mimeType == "application/json" ||
            mimeType == "image/svg+xml"
    }

    fun isSafeRelativeWebPath(baseCanonicalDir: String, targetCanonicalFile: String): Boolean {
        val normalizedBase = if (baseCanonicalDir.endsWith("/")) baseCanonicalDir else "$baseCanonicalDir/"
        return targetCanonicalFile.startsWith(normalizedBase)
    }

    fun generateInsetsCss(top: Int, bottom: Int, left: Int, right: Int): String = buildString {
        appendLine(":root {")
        appendLine("\t--safe-area-inset-top: ${top}px;")
        appendLine("\t--safe-area-inset-right: ${right}px;")
        appendLine("\t--safe-area-inset-bottom: ${bottom}px;")
        appendLine("\t--safe-area-inset-left: ${left}px;")
        appendLine("\t--window-inset-top: var(--safe-area-inset-top, 0px);")
        appendLine("\t--window-inset-bottom: var(--safe-area-inset-bottom, 0px);")
        appendLine("\t--window-inset-left: var(--safe-area-inset-left, 0px);")
        appendLine("\t--window-inset-right: var(--safe-area-inset-right, 0px);")
        appendLine("\t--f7-safe-area-top: var(--window-inset-top, 0px) !important;")
        appendLine("\t--f7-safe-area-bottom: var(--window-inset-bottom, 0px) !important;")
        appendLine("\t--f7-safe-area-left: var(--window-inset-left, 0px) !important;")
        appendLine("\t--f7-safe-area-right: var(--window-inset-right, 0px) !important;")
        append("}")
    }

    fun generateInsetsJs(top: Int, bottom: Int, left: Int, right: Int): String = buildString {
        append("(function() {")
        append(" var s = document.documentElement.style;")
        append(" s.setProperty('--safe-area-inset-top', '${top}px');")
        append(" s.setProperty('--safe-area-inset-right', '${right}px');")
        append(" s.setProperty('--safe-area-inset-bottom', '${bottom}px');")
        append(" s.setProperty('--safe-area-inset-left', '${left}px');")
        append("})();")
    }
}
