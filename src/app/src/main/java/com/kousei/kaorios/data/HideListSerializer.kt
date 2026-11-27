package com.kousei.kaorios.data

import org.json.JSONObject

/**
 * Entry tương ứng một package trong [com.kousei.framework.KaoriosFramework.KAORIOS_HIDE_DEV].
 * Cả [hideDev] và [hideApp] cùng trong một entry để hai card (Hide Dev + Hide App) chia sẻ
 * một nguồn JSON duy nhất.
 */
data class HideListEntry(
    val packageName: String,
    val hideDev: Boolean,
    val hideApp: Boolean
) {
    val active: Boolean get() = hideDev || hideApp
}

/**
 * Parser / serializer cho cùng format JSON mà framework [android.security.kaorios.hides.HideList]
 * đọc. Hỗ trợ migrate CSV cũ → JSON: pkg trong CSV được mặc định cả [hideDev] và [hideApp] = true
 * (giữ hành vi trước update; user có thể điều chỉnh lại trong tab).
 */
object HideListSerializer {

    private const val FIELD_HIDE_DEV = "hidedev"
    private const val FIELD_HIDE_APP = "hideapp"
    private val LEGACY_PACKAGE = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_-]+)+")

    fun isWellFormed(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return true
        if (trimmed.startsWith("{")) return runCatching {
            val root = JSONObject(trimmed)
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isBlank()) return@runCatching false
                val value = root.opt(key)
                if (value !is JSONObject) return@runCatching false
                for (field in listOf(FIELD_HIDE_DEV, FIELD_HIDE_APP)) {
                    if (value.has(field) && value.opt(field) !is Boolean) return@runCatching false
                }
            }
            true
        }.getOrDefault(false)
        return trimmed.split(',').all { it.trim().isEmpty() || LEGACY_PACKAGE.matches(it.trim()) }
    }

    /**
     * Parse JSON object map. Nếu [raw] là CSV cũ (không bắt đầu bằng `{`) thì convert với mọi pkg
     * = {hidedev: true, hideapp: true}.
     */
    fun decode(raw: String?): List<HideListEntry> {
        if (raw == null) return emptyList()
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == ",") return emptyList()
        if (trimmed.startsWith("{")) {
            return runCatching { parseJson(trimmed) }.getOrElse { emptyList() }
        }
        return parseCsv(trimmed)
    }

    private fun parseJson(raw: String): List<HideListEntry> {
        val obj = JSONObject(raw)
        val out = ArrayList<HideListEntry>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next() ?: continue
            if (key.isEmpty()) continue
            val v = obj.opt(key)
            val (hideDev, hideApp) = when (v) {
                is JSONObject -> v.optBoolean(FIELD_HIDE_DEV, false) to v.optBoolean(FIELD_HIDE_APP, false)
                // Giá trị bất thường: gán cả 2 = true để giữ hành vi chặn.
                else -> true to true
            }
            out.add(HideListEntry(packageName = key, hideDev = hideDev, hideApp = hideApp))
        }
        return out.sortedBy { it.packageName.lowercase() }
    }

    private fun parseCsv(raw: String): List<HideListEntry> {
        return raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .map { HideListEntry(packageName = it, hideDev = true, hideApp = true) }
            .sortedBy { it.packageName.lowercase() }
    }

    /**
     * Serialize thành JSON object map; bỏ qua entry không có field nào bật (packageName rỗng sau
     * khi user gỡ cả 2) để không phình Settings value.
     */
    fun encode(entries: List<HideListEntry>): String {
        val obj = JSONObject()
        for (e in entries) {
            val pkg = e.packageName.trim()
            if (pkg.isEmpty()) continue
            if (!e.hideDev && !e.hideApp) continue
            val child = JSONObject()
            child.put(FIELD_HIDE_DEV, e.hideDev)
            child.put(FIELD_HIDE_APP, e.hideApp)
            obj.put(pkg, child)
        }
        return obj.toString()
    }
}
