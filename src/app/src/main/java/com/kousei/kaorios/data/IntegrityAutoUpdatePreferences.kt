package com.kousei.kaorios.data

import android.content.Context

/**
 * Công tắc tự động đồng bộ PIF / Keybox / Security patch sau khi Toolbox-data được làm mới (date-update).
 */
class IntegrityAutoUpdatePreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var autoUpdatePif: Boolean
        get() = prefs.getBoolean(KEY_AUTO_PIF, true)
        set(v) = prefs.edit().putBoolean(KEY_AUTO_PIF, v).apply()

    var autoUpdateKeybox: Boolean
        get() = prefs.getBoolean(KEY_AUTO_KEYBOX, true)
        set(v) = prefs.edit().putBoolean(KEY_AUTO_KEYBOX, v).apply()

    var autoUpdateSecurityPatch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_PATCH, true)
        set(v) = prefs.edit().putBoolean(KEY_AUTO_PATCH, v).apply()

    /**
     * [SECURITY_PATCH_SOURCE_TODAY] — ngày hệ thống dạng yyyyMMdd.
     * [SECURITY_PATCH_SOURCE_FROM_PIF] — lấy từ trường SECURITY_PATCH trong Pif-props.json (bỏ dấu `-`).
     */
    var securityPatchSource: Int
        get() = prefs.getInt(KEY_PATCH_SOURCE, SECURITY_PATCH_SOURCE_TODAY)
        set(v) = prefs.edit().putInt(KEY_PATCH_SOURCE, v).apply()

    var hasInitializedDefaultTargets: Boolean
        get() = prefs.getBoolean(KEY_HAS_INIT_TARGETS, false)
        set(v) = prefs.edit().putBoolean(KEY_HAS_INIT_TARGETS, v).apply()

    var cloudProjectNumberText: String
        get() = prefs.getString(KEY_CLOUD_PROJECT_NUMBER, DEFAULT_PROJECT_NUMBER) ?: DEFAULT_PROJECT_NUMBER
        set(v) = prefs.edit().putString(KEY_CLOUD_PROJECT_NUMBER, v).apply()

    var customIntegrityServerUrl: String
        get() = prefs.getString(KEY_CUSTOM_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL
        set(v) = prefs.edit().putString(KEY_CUSTOM_SERVER_URL, v.trim()).apply()

    var showCustomIntegrityConfig: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CUSTOM_CONFIG, false)
        set(v) = prefs.edit().putBoolean(KEY_SHOW_CUSTOM_CONFIG, v).apply()

    companion object {
        private const val PREFS_NAME = "integrity_auto_update"
        private const val KEY_AUTO_PIF = "auto_pif"
        private const val KEY_AUTO_KEYBOX = "auto_keybox"
        private const val KEY_AUTO_PATCH = "auto_security_patch"
        private const val KEY_PATCH_SOURCE = "security_patch_source"
        private const val KEY_HAS_INIT_TARGETS = "has_init_default_targets"
        private const val KEY_CLOUD_PROJECT_NUMBER = "cloud_project_number"
        private const val KEY_CUSTOM_SERVER_URL = "custom_integrity_server_url"
        private const val KEY_SHOW_CUSTOM_CONFIG = "show_custom_integrity_config"

        const val DEFAULT_PROJECT_NUMBER = "359916128526"
        const val DEFAULT_SERVER_URL = "https://integrity.hzzmonet.io.vn/api/check"
        const val SECURITY_PATCH_SOURCE_TODAY = 0
        const val SECURITY_PATCH_SOURCE_FROM_PIF = 1
    }
}
