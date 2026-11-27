package com.kousei.kaorios.data

import org.json.JSONObject

object SettingsTransfer {
    val globalKeys = setOf(
        "kaorios_spoof_photos", "kaorios_spoof_netflix", "kaorios_spoof_disney_plus",
        "kaorios_spoof_gms", "kaorios_spoof_vending", "kaorios_spoof_gameprops",
        "kaorios_gameprops_json", "kaorios_pif_json", "kaorios_target_txt",
        "kaorios_secure_flag", "kaorios_hide_dev_work", "kaorios_hide_app_work",
        "kaorios_secure_flag_work", "kaorios_advanced_features", "kaorios_security_patch"
    )
    val secureKeys = setOf("per_apps_device_spoof", "per_apps_device_spoof_enabled", "custom_spoof_profiles")

    fun encode(global: Map<String, String>, secure: Map<String, String>): String = JSONObject().apply {
        put("format", "kaorios-settings")
        put("version", 1)
        put("global", JSONObject(global.filterKeys { it in globalKeys }))
        put("secure", JSONObject(secure.filterKeys { it in secureKeys }))
    }.toString(2)

    fun decode(raw: String): Pair<Map<String, String>, Map<String, String>> {
        require(raw.length <= 2_000_000) { "Settings file is too large" }
        val root = JSONObject(raw)
        require(root.getString("format") == "kaorios-settings" && root.getInt("version") == 1) { "Unsupported settings format" }
        fun read(name: String, allowed: Set<String>): Map<String, String> {
            val obj = root.getJSONObject(name)
            return obj.keys().asSequence().associateWith { key ->
                require(key in allowed) { "Unsupported setting: $key" }
                val value = obj.get(key)
                require(value is String) { "Setting must be a string: $key" }
                value
            }
        }
        return read("global", globalKeys) to read("secure", secureKeys)
    }
}
