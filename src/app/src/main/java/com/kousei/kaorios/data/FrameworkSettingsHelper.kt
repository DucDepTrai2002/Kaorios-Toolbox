package com.kousei.kaorios.data

import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.nativebridge.NativeToolbox
import org.json.JSONArray
import org.json.JSONObject
import java.util.LinkedHashMap

enum class TrickyPackageMode {
    AUTO,
    LEAF_HACK,
    GENERATE,
    SKIP
}

/**
 * Một entry target list cho TrickyStore.
 *
 * - [mode]: AUTO / LEAF_HACK (`?`) / GENERATE (`!`) / SKIP (`-`).
 * - [usePif]: nếu true thì khi dựng lại / ký lại chứng chỉ ở framework, các tag attestation
 *   BRAND / DEVICE / PRODUCT / MANUFACTURER / MODEL sẽ được lấy từ PIF JSON
 *   (`kaorios_pif_json`) thay vì giá trị mặc định của thiết bị. Hiển thị bằng hậu tố `#`
 *   trên dòng cấu hình (ví dụ `com.VCB!#`, `com.VCB?#`, `com.VCB#`).
 */
data class TrickyPackageLine(
    val packageName: String,
    val mode: TrickyPackageMode,
    val usePif: Boolean = false
)
data class GamePropPair(val key: String, val value: String)
data class GamePropsEntry(val packageName: String, val props: List<GamePropPair>)

data class KeyboxAlgorithmCertCount(val algorithmLabel: String, val certificateCount: Int)

data class KeyboxSummaryInfo(
    val deviceId: String?,
    /** Thứ tự xuất hiện trong XML, ví dụ "ECDSA, RSA". */
    val keyAlgorithmsDisplay: String,
    /**
     * Mỗi thuật toán: tổng số khối PEM trong chuỗi chứng chỉ + 1 nếu có [PrivateKey] không rỗng.
     */
    val perAlgorithm: List<KeyboxAlgorithmCertCount>
) {
    fun totalPemPiecesFor(algorithmLabel: String): Int =
        perAlgorithm.firstOrNull { it.algorithmLabel == algorithmLabel }?.certificateCount ?: 0
}

sealed class KeyboxSummaryResult {
    data object Empty : KeyboxSummaryResult()
    data object ParseError : KeyboxSummaryResult()
    data class Ok(val info: KeyboxSummaryInfo) : KeyboxSummaryResult()
}

object FrameworkSettingsHelper {

    private fun String.trimAsciiWhitespace(): String = trim { it.code in 0x09..0x0D || it == ' ' }

    fun boolToSetting(on: Boolean): String = if (on) "1" else "0"

    /**
     * Đọc boolean Global Kaorios: `1` / `true` → bật, `0` / `false` → tắt;
     * null, rỗng hoặc giá trị không nhận diện → [default].
     */
    fun settingToBool(value: String?, default: Boolean = false): Boolean {
        return try {
            NativeToolbox.parseSettingBoolean(value, default)
        } catch (_: UnsatisfiedLinkError) {
            when (value?.trimAsciiWhitespace()?.lowercase()) {
                "1", "true" -> true
                "0", "false" -> false
                else -> default
            }
        }
    }

    /** Đọc chuỗi Global `kaorios_keybox_apply_all_mode` (`auto` / `leaf` / `gen`); mặc định Gen. */
    fun applyAllModeRawToEnum(raw: String?): TrickyPackageMode {
        val mode = try {
            NativeToolbox.applyAllMode(raw)
        } catch (_: UnsatisfiedLinkError) {
            when (raw?.trimAsciiWhitespace()?.lowercase()) {
                "auto" -> 0
                "leaf" -> 1
                else -> 2
            }
        }
        return when (mode) {
            0 -> TrickyPackageMode.AUTO
            1 -> TrickyPackageMode.LEAF_HACK
            else -> TrickyPackageMode.GENERATE
        }
    }

    fun applyAllModeEnumToRaw(mode: TrickyPackageMode): String = when (mode) {
        TrickyPackageMode.AUTO -> "auto"
        TrickyPackageMode.LEAF_HACK -> "leaf"
        TrickyPackageMode.GENERATE -> "gen"
        // SKIP is meaningful only for an explicit target package.  Apply-all
        // must never turn every otherwise-unmatched caller into a skip rule.
        TrickyPackageMode.SKIP -> throw IllegalArgumentException("SKIP is not valid for Apply all")
    }

    /** true nếu chưa có giá trị hợp lệ (null, blank, hoặc không phải 0/1/true/false). */
    fun needsKaoriosBoolDefault(value: String?): Boolean {
        return try {
            NativeToolbox.needsSettingBooleanDefault(value)
        } catch (_: UnsatisfiedLinkError) {
            when (value?.trimAsciiWhitespace()?.lowercase()) {
                "1", "true", "0", "false" -> false
                else -> true
            }
        }
    }

    /** Validate raw structure, sanitize formatting, then validate the stored XML again. */
    fun cleanAndValidateKeybox(xml: String): String =
        KeyboxXmlValidator.cleanAndValidate(xml, KaoriosFramework::sanitizeKeyboxXml)

    /**
     * Tóm tắt keybox: DeviceID, thuật toán khóa, theo RSA/ECDSA: tổng (số [Certificate] + 1 nếu có private PEM).
     */
    /**
     * Tóm tắt XML **thô** đang lưu (đọc/preview) — không qua [cleanAndValidateKeybox] / KeyBoxXmlSanitizer.
     */
    fun summarizeKeyboxXml(xml: String): KeyboxSummaryResult {
        if (xml.isBlank()) return KeyboxSummaryResult.Empty
        val raw = xml.trim()
        if (raw.isEmpty()) return KeyboxSummaryResult.Empty
        return try {
            KeyboxSummaryResult.Ok(parseKeyboxSummaryInternal(raw))
        } catch (_: Exception) {
            KeyboxSummaryResult.ParseError
        }
    }

    private fun parseKeyboxSummaryInternal(xml: String): KeyboxSummaryInfo {
        val document = com.kousei.keybox.KeyboxXmlParser.parse(xml)
        val counts = LinkedHashMap<String, Int>()
        for (entry in document.entries) {
            val label = if (entry.algorithm == "EC") "ECDSA" else "RSA"
            counts[label] = (counts[label] ?: 0) + entry.certificates.size + 1
        }
        return KeyboxSummaryInfo(
            deviceId = document.deviceId,
            keyAlgorithmsDisplay = counts.keys.joinToString(", "),
            perAlgorithm = counts.map { (label, count) -> KeyboxAlgorithmCertCount(label, count) }
        )
    }

    fun parseTargetLines(text: String): List<TrickyPackageLine> {
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) {
            val fromJson = parseTargetJson(trimmed)
            if (fromJson.isNotEmpty()) {
                return normalizeTrickyPackageLines(fromJson)
            }
        }
        val out = ArrayList<TrickyPackageLine>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            // Hậu tố thứ tự: `#` (use PIF) đứng cuối cùng, sau `!` hoặc `?`.
            var working = line
            var usePif = false
            if (working.endsWith("#")) {
                usePif = true
                working = working.dropLast(1).trim()
                if (working.isEmpty()) continue
            }
            when {
                working.endsWith("!") -> {
                    val pkg = working.dropLast(1).trim()
                    if (isValidTargetPackage(pkg)) {
                        out.add(TrickyPackageLine(pkg, TrickyPackageMode.GENERATE, usePif))
                    }
                }
                working.endsWith("?") -> {
                    val pkg = working.dropLast(1).trim()
                    if (isValidTargetPackage(pkg)) {
                        out.add(TrickyPackageLine(pkg, TrickyPackageMode.LEAF_HACK, usePif))
                    }
                }
                working.endsWith("-") -> {
                    val pkg = working.dropLast(1).trim()
                    if (isValidTargetPackage(pkg)) {
                        out.add(TrickyPackageLine(pkg, TrickyPackageMode.SKIP, usePif))
                    }
                }
                else -> {
                    if (isValidTargetPackage(working)) {
                        out.add(TrickyPackageLine(working, TrickyPackageMode.AUTO, usePif))
                    }
                }
            }
        }
        return normalizeTrickyPackageLines(out)
    }

    fun parseTargetJson(json: String): List<TrickyPackageLine> {
        val out = ArrayList<TrickyPackageLine>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val pkg = obj.optString("package", "").trim()
                if (isValidTargetPackage(pkg)) {
                    val modeStr = obj.optString("mode", "AUTO").trim().uppercase()
                    val mode = when (modeStr) {
                        "LEAF_HACK", "LEAF", "?" -> TrickyPackageMode.LEAF_HACK
                        "GENERATE", "GEN", "!" -> TrickyPackageMode.GENERATE
                        "SKIP", "-" -> TrickyPackageMode.SKIP
                        else -> TrickyPackageMode.AUTO
                    }
                    val usePif = obj.optBoolean("usePif", false) || obj.optBoolean("pif", false)
                    out.add(TrickyPackageLine(pkg, mode, usePif))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun isValidTargetPackage(value: String): Boolean =
        Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+").matches(value)

    fun serializeTargetLines(lines: List<TrickyPackageLine>): String {
        return normalizeTrickyPackageLines(lines)
            .filter { it.packageName.isNotBlank() }
            .joinToString("\n") { entry ->
                val base = when (entry.mode) {
                    TrickyPackageMode.AUTO -> entry.packageName.trim()
                    TrickyPackageMode.LEAF_HACK -> "${entry.packageName.trim()}?"
                    TrickyPackageMode.GENERATE -> "${entry.packageName.trim()}!"
                    TrickyPackageMode.SKIP -> "${entry.packageName.trim()}-"
                }
                if (entry.usePif) "$base#" else base
            }
    }

    fun serializeTargetJson(lines: List<TrickyPackageLine>): String {
        val arr = JSONArray()
        for (entry in normalizeTrickyPackageLines(lines)) {
            if (entry.packageName.isBlank()) continue
            val obj = JSONObject()
            obj.put("package", entry.packageName.trim())
            obj.put("mode", entry.mode.name)
            if (entry.usePif) {
                obj.put("usePif", true)
            }
            arr.put(obj)
        }
        return try {
            arr.toString(2)
        } catch (_: Exception) {
            arr.toString()
        }
    }

    fun normalizeTrickyPackageLines(lines: List<TrickyPackageLine>): List<TrickyPackageLine> {
        val normalized = LinkedHashMap<String, TrickyPackageLine>()
        for (entry in lines) {
            val pkg = entry.packageName.trim()
            if (pkg.isEmpty()) continue
            val key = pkg.lowercase()
            val incoming = entry.copy(packageName = pkg)
            val old = normalized[key]
            if (old == null) {
                normalized[key] = incoming
                continue
            }
            val resolvedMode = when {
                incoming.mode == TrickyPackageMode.AUTO && old.mode != TrickyPackageMode.AUTO -> old.mode
                incoming.mode != TrickyPackageMode.AUTO -> incoming.mode
                else -> old.mode
            }
            normalized[key] = old.copy(
                mode = resolvedMode,
                packageName = pkg,
                usePif = old.usePif || incoming.usePif
            )
        }
        return normalized.values.toList()
    }

    fun tryParseGamePropsJson(text: String): List<GamePropsEntry>? {
        if (text.isBlank()) return emptyList()
        return try {
            parseGamePropsJsonInternal(text)
        } catch (_: Exception) {
            null
        }
    }

    fun parseGamePropsJson(text: String): List<GamePropsEntry> {
        return tryParseGamePropsJson(text) ?: emptyList()
    }

    fun configurePhotosSpoof(raw: String, enabled: Boolean): String {
        val root = if (raw.isBlank()) JSONObject() else JSONObject(raw)
        val games = if (root.has("games")) root.getJSONObject("games") else JSONObject()
        val pkg = "com.google.android.apps.photos"
        if (enabled) {
            games.put(pkg, JSONObject().apply {
                put("BRAND", "google")
                put("MANUFACTURER", "Google")
                put("DEVICE", "marlin")
                put("PRODUCT", "marlin")
                put("HARDWARE", "marlin")
                put("ID", "QP1A.191005.007.A3")
                put("MODEL", "Pixel XL")
                put("FINGERPRINT", "google/marlin/marlin:10/QP1A.191005.007.A3/5972272:user/release-keys")
            })
            root.put("enabled", true)
        } else {
            games.remove(pkg)
        }
        root.put("games", games)
        return root.toString(2)
    }

    fun serializeGamePropsJson(entries: List<GamePropsEntry>): String {
        val games = JSONObject()
        for (entry in entries) {
            val pkg = entry.packageName.trim()
            if (pkg.isEmpty()) continue

            val propsObj = JSONObject()
            for (prop in entry.props) {
                val key = prop.key.trim()
                val value = prop.value.trim()
                if (key.isEmpty() || value.isEmpty()) continue
                propsObj.put(key, value)
            }
            if (propsObj.length() > 0) {
                games.put(pkg, propsObj)
            }
        }
        // The framework defaults an absent "enabled" to on only from its
        // current build onward; older framework DEX files treat the absence as
        // disabled. Write the flag explicitly so either side spoofs.
        return JSONObject().apply {
            put("games", games)
            put("enabled", games.length() > 0)
        }.toString(2)
    }

    private fun parseGamePropsJsonInternal(text: String): List<GamePropsEntry> {
        val root = JSONObject(text)
        val games = root.optJSONObject("games") ?: return emptyList()
        val out = ArrayList<GamePropsEntry>()

        val gameKeys = games.keys()
        while (gameKeys.hasNext()) {
            val packageName = gameKeys.next().trim()
            if (packageName.isEmpty()) continue

            val propsObj = games.optJSONObject(packageName) ?: continue
            val props = ArrayList<GamePropPair>()

            val propKeys = propsObj.keys()
            while (propKeys.hasNext()) {
                val key = propKeys.next().trim()
                if (key.isEmpty()) continue
                val raw = propsObj.opt(key) ?: continue
                if (raw == JSONObject.NULL) continue
                val value = raw.toString().trim()
                if (value.isEmpty()) continue
                props.add(GamePropPair(key, value))
            }

            if (props.isNotEmpty()) {
                out.add(GamePropsEntry(packageName, props))
            }
        }

        return out.sortedBy { it.packageName.lowercase() }
    }

    fun isPifConfigJson(content: String): Boolean {
        return try {
            NativeToolbox.isJsonObject(content)
        } catch (_: UnsatisfiedLinkError) {
            content.trimAsciiWhitespace().startsWith('{')
        }
    }

    private val PIF_CORE_FIELD_ORDER: List<String> = listOf(
        "MANUFACTURER", "BRAND", "MODEL", "PRODUCT", "DEVICE",
        "FINGERPRINT", "SECURITY_PATCH", "DEVICE_INITIAL_SDK_INT", "FIRST_API_LEVEL"
    )

    private val RETIRED_PIF_OPTION_KEYS: Set<String> = setOf(
        "spoofbuild", "spoofprops", "spoofprovider", "spoofsignature",
        "spoofvendingfinger", "spoofvendingbuild", "spoofvendingprofile",
        "spoofvendingsdk", "spoofgms", "spoofvending", "spoofplaystore",
        "spoofphotos", "verboselogs", "verbose_logs", "debug"
    )

    fun isRetiredPifKey(key: String): Boolean = key.trim().lowercase() in RETIRED_PIF_OPTION_KEYS

    fun normalizePifConfig(content: String): String {
        if (content.isBlank()) return ""
        val asJson = isPifConfigJson(content)
        val map = parsePifConfigToMap(content)
        if (map.isEmpty()) return content.trim()
        val cleaned = LinkedHashMap<String, String>()
        var changed = false
        for ((key, value) in map) {
            if (isRetiredPifKey(key)) {
                changed = true
            } else {
                cleaned[key] = value
                if (key.equals("SECURITY_PATCH", true) || key.equals("*.security_patch", true)) {
                    changed = true
                }
            }
        }
        if (cleaned.isEmpty()) return if (changed) "" else content.trim()
        return if (changed) serializePifConfigMap(cleaned, asJson) else content
    }

    private fun normalizePifPatch(key: String, value: String): String =
        if (key.equals("SECURITY_PATCH", true) || key.equals("*.security_patch", true)) {
            SecurityPatchFormatter.compactFromPifSecurityPatchField(value) ?: value
        } else value

    fun parsePifConfigToMap(content: String): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        val t = content.trim()
        if (t.isEmpty()) return out
        if (t.startsWith("{")) {
            try {
                val obj = JSONObject(t)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()?.trim().orEmpty()
                    if (k.isEmpty()) continue
                    val raw = obj.opt(k) ?: continue
                    if (raw == JSONObject.NULL) continue
                    val v = raw.toString().trim()
                    if (v.isNotEmpty()) out[k] = normalizePifPatch(k, v)
                }
            } catch (_: Exception) {
            }
            return out
        }
        for (raw in content.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val k = line.substring(0, eq).trim()
            var v = line.substring(eq + 1).trim()
            val ci = v.indexOf('#')
            if (ci >= 0) v = v.substring(0, ci).trim()
            if (k.isNotEmpty() && v.isNotEmpty()) out[k] = normalizePifPatch(k, v)
        }
        return out
    }

    /** Thứ tự field editor PIF: core fields theo thứ tự chuẩn trước, các key bổ sung sau. */
    fun pifFieldKeysForEditor(content: String): List<String> {
        val map = parsePifConfigToMap(content)
        if (map.isEmpty()) return emptyList()
        return map.keys
            .filterNot(::isRetiredPifKey)
            .sortedWith { a, b ->
                val idxA = PIF_CORE_FIELD_ORDER.indexOfFirst { it.equals(a, ignoreCase = true) }
                val idxB = PIF_CORE_FIELD_ORDER.indexOfFirst { it.equals(b, ignoreCase = true) }
                when {
                    idxA >= 0 && idxB >= 0 -> idxA.compareTo(idxB)
                    idxA >= 0 -> -1
                    idxB >= 0 -> 1
                    else -> a.compareTo(b, ignoreCase = true)
                }
            }
    }

    fun mergePifFieldChange(content: String, key: String, newValue: String): String {
        val asJson = isPifConfigJson(content)
        val map = parsePifConfigToMap(content)
        map.keys.removeAll(::isRetiredPifKey)
        val trimmed = newValue.trim()
        val oldPatch = map["SECURITY_PATCH"] ?: map["*.security_patch"]
        if (trimmed.isEmpty()) {
            map.remove(key)
            if (key == "SECURITY_PATCH") {
                map.remove("*.security_patch")
            } else if (key == "*.security_patch") {
                map.remove("SECURITY_PATCH")
            }
        } else {
            map[key] = trimmed
            if (key == "SECURITY_PATCH") {
                val currentWildcard = map["*.security_patch"]
                if (currentWildcard != null && currentWildcard == oldPatch) {
                    map["*.security_patch"] = trimmed
                }
            } else if (key == "*.security_patch") {
                val currentPatch = map["SECURITY_PATCH"]
                if (currentPatch == null || currentPatch == oldPatch) {
                    map["SECURITY_PATCH"] = trimmed
                }
            }
        }
        return serializePifConfigMap(map, asJson)
    }

    fun serializePifConfigMap(map: Map<String, String>, asJson: Boolean): String {
        if (map.isEmpty()) return ""
        val orderedKeys = map.keys.sortedWith { a, b -> a.compareTo(b, ignoreCase = true) }
        if (asJson) {
            val o = JSONObject()
            for (k in orderedKeys) {
                val v = map[k] ?: continue
                if (v.isEmpty()) continue
                o.put(k, v)
            }
            return try {
                o.toString(2)
            } catch (_: Exception) {
                o.toString()
            }
        }
        val lines = ArrayList<String>()
        for (k in orderedKeys) {
            val v = map[k] ?: continue
            if (v.isEmpty()) continue
            lines.add("$k=$v")
        }
        return lines.joinToString("\n")
    }

    /**
     * Parse Evolution-X style per_apps_device_spoof string ("pkg1:ID1,pkg2:ID2,...")
     * into a map of lowercase package name to profile ID.
     */
    fun parsePerAppSpoof(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (entry in raw.split(",")) {
            val parts = entry.split(":")
            if (parts.size == 2) {
                val pkg = parts[0].trim().lowercase()
                val id = parts[1].trim()
                if (pkg.isNotEmpty() && id.isNotEmpty()) {
                    result[pkg] = id
                }
            }
        }
        return result
    }

    /**
     * Serialize map of package name to profile ID into Evolution-X format: "pkg1:ID1,pkg2:ID2,..."
     */
    fun serializePerAppSpoof(map: Map<String, String>): String {
        return map.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .joinToString(",") { "${it.key.trim().lowercase()}:${it.value.trim()}" }
    }
}
