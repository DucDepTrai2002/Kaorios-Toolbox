package com.kousei.kaorios.data

import com.kousei.framework.KaoriosFramework
import org.json.JSONArray
import org.json.JSONObject

/**
 * Model một rule trong [KaoriosFramework.KAORIOS_HMA_CONFIG] — trường ánh xạ 1:1
 * với parser của framework ([android.security.kaorios.hides.HmaPolicy.AppRule]).
 */
data class HmaAppRule(
    val useWhitelist: Boolean = false,
    val excludeSystemApps: Boolean = true,
    val hideInstallationSource: Boolean = false,
    val hideSystemInstallationSource: Boolean = false,
    val excludeTargetInstallationSource: Boolean = false,
    val extraAppList: List<String> = emptyList(),
    val extraOppositeAppList: List<String> = emptyList(),
    val applyTemplates: List<String> = emptyList(),
    val applyPresets: List<String> = emptyList(),
    val applySettingTemplates: List<String> = emptyList(),
    val applySettingsPresets: List<String> = emptyList()
)

data class HmaSettingReplacement(
    val database: String,
    val name: String,
    val value: String?
)

data class HmaConfig(
    val scope: LinkedHashMap<String, HmaAppRule> = LinkedHashMap(),
    val templates: LinkedHashMap<String, List<String>> = LinkedHashMap(),
    val settingTemplates: LinkedHashMap<String, List<HmaSettingReplacement>> =
        LinkedHashMap(),
    val ignoredPackagesForPresets: List<String> = emptyList(),
    val installSourceSpoof: List<String> = emptyList(),
    val webViewProtection: Boolean = false,
    val detailLog: Boolean = false
) {
    companion object {
        /** Framework chỉ chấp nhận configVersion này. */
        const val CONFIG_VERSION = 1
    }
}

/**
 * Serializer cho [KaoriosFramework.KAORIOS_HMA_CONFIG] — format JSON tương thích
 * HMA-OSS mà [android.security.kaorios.hides.HmaPolicy] parse. Ghi qua
 * [com.kousei.kaorios.system.SystemManager.putGlobalString].
 *
 * <p>Config rỗng (scope trống) nên ghi chuỗi rỗng để framework về allow-all.
 */
object HmaConfigSerializer {

    private const val KEY_CONFIG_VERSION = "configVersion"
    private const val KEY_SCOPE = "scope"
    private const val KEY_TEMPLATES = "templates"
    private const val KEY_SETTING_TEMPLATES = "settingsTemplates"
    private const val KEY_IGNORED_FOR_PRESETS = "ignoredPackagesForPresets"
    private const val KEY_INSTALL_SOURCE_SPOOF = "installSourceSpoof"
    private const val KEY_WEBVIEW_PROTECTION = "webViewProtection"
    private const val KEY_DETAIL_LOG = "detailLog"

    // --- Rule fields ---
    private const val KEY_USE_WHITELIST = "useWhitelist"
    private const val KEY_EXCLUDE_SYSTEM_APPS = "excludeSystemApps"
    private const val KEY_HIDE_INSTALL_SOURCE = "hideInstallationSource"
    private const val KEY_HIDE_SYSTEM_INSTALL_SOURCE = "hideSystemInstallationSource"
    private const val KEY_EXCLUDE_OWN_INSTALL_SOURCE = "excludeTargetInstallationSource"
    private const val KEY_EXTRA_APP_LIST = "extraAppList"
    private const val KEY_EXTRA_OPPOSITE_APP_LIST = "extraOppositeAppList"
    private const val KEY_APPLY_TEMPLATES = "applyTemplates"
    private const val KEY_APPLY_PRESETS = "applyPresets"
    private const val KEY_APPLY_SETTING_TEMPLATES = "applySettingTemplates"
    private const val KEY_APPLY_SETTINGS_PRESETS = "applySettingsPresets"

    // --- Setting template fields ---
    private const val KEY_SETTINGS_LIST = "settingsList"
    private const val KEY_DATABASE = "database"
    private const val KEY_NAME = "name"
    private const val KEY_VALUE = "value"
    private const val KEY_APP_LIST = "appList"

    /** Encode config thành JSON; giữ thứ tự key để diff dễ đọc. */
    fun encode(config: HmaConfig): String {
        val root = JSONObject()
        root.put(KEY_CONFIG_VERSION, HmaConfig.CONFIG_VERSION)
        root.put(KEY_WEBVIEW_PROTECTION, config.webViewProtection)
        root.put(KEY_DETAIL_LOG, config.detailLog)
        root.put(
            KEY_IGNORED_FOR_PRESETS,
            stringArray(config.ignoredPackagesForPresets)
        )
        root.put(KEY_INSTALL_SOURCE_SPOOF, stringArray(config.installSourceSpoof))

        val scope = JSONObject()
        for ((caller, rule) in config.scope) {
            scope.put(caller, encodeRule(rule))
        }
        root.put(KEY_SCOPE, scope)

        val templates = JSONObject()
        for ((name, packages) in config.templates) {
            val template = JSONObject()
            template.put(KEY_APP_LIST, stringArray(packages))
            templates.put(name, template)
        }
        root.put(KEY_TEMPLATES, templates)

        val settingTemplates = JSONObject()
        for ((name, replacements) in config.settingTemplates) {
            val template = JSONObject()
            val list = JSONArray()
            for (rep in replacements) {
                val item = JSONObject()
                item.put(KEY_DATABASE, rep.database)
                item.put(KEY_NAME, rep.name)
                if (rep.value == null) item.put(KEY_VALUE, JSONObject.NULL)
                else item.put(KEY_VALUE, rep.value)
                list.put(item)
            }
            template.put(KEY_SETTINGS_LIST, list)
            settingTemplates.put(name, template)
        }
        root.put(KEY_SETTING_TEMPLATES, settingTemplates)
        return root.toString(2)
    }

    /**
     * Parse raw config từ Global; trả null khi rỗng/sai version/hỏng cấu trúc —
     * caller hiển thị lỗi thay vì ghi đè dữ liệu tốt bằng null.
     */
    fun decode(raw: String?): HmaConfig? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw.trim())
            if (!root.has(KEY_CONFIG_VERSION)) return@runCatching null
            if (root.optInt(KEY_CONFIG_VERSION, -1) != HmaConfig.CONFIG_VERSION) {
                return@runCatching null
            }
            val config = HmaConfig(
                webViewProtection = root.optBoolean(KEY_WEBVIEW_PROTECTION, false),
                detailLog = root.optBoolean(KEY_DETAIL_LOG, false),
                ignoredPackagesForPresets =
                    stringList(root.optJSONArray(KEY_IGNORED_FOR_PRESETS)),
                installSourceSpoof =
                    stringList(root.optJSONArray(KEY_INSTALL_SOURCE_SPOOF))
            )

            val scopeJson = root.optJSONObject(KEY_SCOPE) ?: JSONObject()
            val scopeKeys = scopeJson.keys()
            while (scopeKeys.hasNext()) {
                val caller = scopeKeys.next()
                val ruleJson = scopeJson.optJSONObject(caller) ?: continue
                config.scope[caller] = decodeRule(ruleJson)
            }

            val templatesJson = root.optJSONObject(KEY_TEMPLATES) ?: JSONObject()
            val templateKeys = templatesJson.keys()
            while (templateKeys.hasNext()) {
                val name = templateKeys.next()
                val template = templatesJson.optJSONObject(name) ?: continue
                config.templates[name] =
                    stringList(template.optJSONArray(KEY_APP_LIST))
            }

            val stJson = root.optJSONObject(KEY_SETTING_TEMPLATES) ?: JSONObject()
            val stKeys = stJson.keys()
            while (stKeys.hasNext()) {
                val name = stKeys.next()
                val template = stJson.optJSONObject(name) ?: continue
                val list = mutableListOf<HmaSettingReplacement>()
                val arr = template.optJSONArray(KEY_SETTINGS_LIST) ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val dbName = item.optString(KEY_DATABASE, "global")
                    val settingName = item.optString(KEY_NAME, "")
                    if (settingName.isEmpty()) continue
                    if (dbName !in setOf("global", "secure", "system")) continue
                    val value: String? = when {
                        !item.has(KEY_VALUE) || item.isNull(KEY_VALUE) -> null
                        else -> item.optString(KEY_VALUE, null)
                    }
                    list.add(HmaSettingReplacement(dbName, settingName, value))
                }
                config.settingTemplates[name] = list
            }
            config
        }.getOrNull()
    }

    /** Reject saved structures that decode would silently drop before an editor can overwrite them. */
    fun isWellFormed(raw: String): Boolean = runCatching {
        val root = JSONObject(raw.trim())
        if (decode(raw) == null) return@runCatching false
        for (key in listOf(KEY_SCOPE, KEY_TEMPLATES, KEY_SETTING_TEMPLATES)) {
            if (!root.has(key)) continue
            val group = root.optJSONObject(key) ?: return@runCatching false
            val names = group.keys()
            while (names.hasNext()) {
                val entry = group.optJSONObject(names.next()) ?: return@runCatching false
                if (key == KEY_SCOPE) {
                    for (field in listOf(KEY_USE_WHITELIST, KEY_EXCLUDE_SYSTEM_APPS,
                            KEY_HIDE_INSTALL_SOURCE, KEY_HIDE_SYSTEM_INSTALL_SOURCE,
                            KEY_EXCLUDE_OWN_INSTALL_SOURCE)) {
                        if (entry.has(field) && entry.opt(field) !is Boolean) return@runCatching false
                    }
                    for (field in listOf(KEY_EXTRA_APP_LIST, KEY_EXTRA_OPPOSITE_APP_LIST,
                            KEY_APPLY_TEMPLATES, KEY_APPLY_PRESETS, KEY_APPLY_SETTING_TEMPLATES,
                            KEY_APPLY_SETTINGS_PRESETS)) {
                        if (entry.has(field) && !isStringArray(entry.optJSONArray(field))) return@runCatching false
                    }
                } else {
                    val arrayKey = if (key == KEY_TEMPLATES) KEY_APP_LIST else KEY_SETTINGS_LIST
                    if (entry.has(arrayKey) &&
                        (if (key == KEY_TEMPLATES) !isStringArray(entry.optJSONArray(arrayKey))
                            else entry.optJSONArray(arrayKey) == null)) return@runCatching false
                    if (key == KEY_SETTING_TEMPLATES) {
                        val items = entry.optJSONArray(KEY_SETTINGS_LIST) ?: continue
                        for (i in 0 until items.length()) {
                            val item = items.optJSONObject(i) ?: return@runCatching false
                            if (item.opt(KEY_NAME) !is String || item.optString(KEY_NAME).isEmpty() ||
                                (item.has(KEY_DATABASE) && item.opt(KEY_DATABASE) !is String) ||
                                item.optString(KEY_DATABASE, "global") !in setOf("global", "secure", "system") ||
                                (item.has(KEY_VALUE) && !item.isNull(KEY_VALUE) && item.opt(KEY_VALUE) !is String)) {
                                return@runCatching false
                            }
                        }
                    }
                }
            }
        }
        if (root.has(KEY_IGNORED_FOR_PRESETS) && !isStringArray(root.optJSONArray(KEY_IGNORED_FOR_PRESETS))) {
            return@runCatching false
        }
        if (root.has(KEY_INSTALL_SOURCE_SPOOF) && !isStringArray(root.optJSONArray(KEY_INSTALL_SOURCE_SPOOF))) {
            return@runCatching false
        }
        if (root.has(KEY_WEBVIEW_PROTECTION) && root.opt(KEY_WEBVIEW_PROTECTION) !is Boolean) return@runCatching false
        if (root.has(KEY_DETAIL_LOG) && root.opt(KEY_DETAIL_LOG) !is Boolean) return@runCatching false
        true
    }.getOrDefault(false)

    private fun isStringArray(values: JSONArray?): Boolean {
        if (values == null) return false
        for (i in 0 until values.length()) {
            val value = values.opt(i)
            if (value !is String || value.isBlank()) return false
        }
        return true
    }

    /** Config tối thiểu hợp lệ: có ít nhất 1 rule, 1 template hoặc 1 app spoof installer. */
    fun isEmpty(config: HmaConfig): Boolean =
        config.scope.isEmpty() && config.templates.isEmpty() &&
            config.settingTemplates.isEmpty() && config.installSourceSpoof.isEmpty()

    private fun encodeRule(rule: HmaAppRule): JSONObject {
        val obj = JSONObject()
        obj.put(KEY_USE_WHITELIST, rule.useWhitelist)
        obj.put(KEY_EXCLUDE_SYSTEM_APPS, rule.excludeSystemApps)
        obj.put(KEY_HIDE_INSTALL_SOURCE, rule.hideInstallationSource)
        obj.put(KEY_HIDE_SYSTEM_INSTALL_SOURCE, rule.hideSystemInstallationSource)
        obj.put(KEY_EXCLUDE_OWN_INSTALL_SOURCE, rule.excludeTargetInstallationSource)
        obj.put(KEY_EXTRA_APP_LIST, stringArray(rule.extraAppList))
        obj.put(KEY_EXTRA_OPPOSITE_APP_LIST, stringArray(rule.extraOppositeAppList))
        obj.put(KEY_APPLY_TEMPLATES, stringArray(rule.applyTemplates))
        obj.put(KEY_APPLY_PRESETS, stringArray(rule.applyPresets))
        obj.put(KEY_APPLY_SETTING_TEMPLATES, stringArray(rule.applySettingTemplates))
        obj.put(KEY_APPLY_SETTINGS_PRESETS, stringArray(rule.applySettingsPresets))
        return obj
    }

    private fun decodeRule(obj: JSONObject): HmaAppRule = HmaAppRule(
        useWhitelist = obj.optBoolean(KEY_USE_WHITELIST, false),
        excludeSystemApps = obj.optBoolean(KEY_EXCLUDE_SYSTEM_APPS, true),
        hideInstallationSource = obj.optBoolean(KEY_HIDE_INSTALL_SOURCE, false),
        hideSystemInstallationSource =
            obj.optBoolean(KEY_HIDE_SYSTEM_INSTALL_SOURCE, false),
        excludeTargetInstallationSource =
            obj.optBoolean(KEY_EXCLUDE_OWN_INSTALL_SOURCE, false),
        extraAppList = stringList(obj.optJSONArray(KEY_EXTRA_APP_LIST)),
        extraOppositeAppList = stringList(obj.optJSONArray(KEY_EXTRA_OPPOSITE_APP_LIST)),
        applyTemplates = stringList(obj.optJSONArray(KEY_APPLY_TEMPLATES)),
        applyPresets = stringList(obj.optJSONArray(KEY_APPLY_PRESETS)),
        applySettingTemplates = stringList(obj.optJSONArray(KEY_APPLY_SETTING_TEMPLATES)),
        applySettingsPresets = stringList(obj.optJSONArray(KEY_APPLY_SETTINGS_PRESETS))
    )

    private fun stringArray(values: List<String>): JSONArray {
        val arr = JSONArray()
        for (v in values) {
            if (v.isNotBlank()) arr.put(v.trim())
        }
        return arr
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i, null) ?: continue
            if (v.isNotBlank()) out.add(v.trim())
        }
        return out
    }
}
