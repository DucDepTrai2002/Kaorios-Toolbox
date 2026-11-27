package com.kousei.kaorios.system

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import java.io.File

class SettingsManager(val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("kaorios_settings", Context.MODE_PRIVATE)

    init {
        // Reconcile launcher alias state with PackageManager on init
        reconcileLauncherState()
    }

    /**
     * Reconcile launcher icon hidden preference with actual PackageManager component state.
     * Prevents launcher icon from unexpectedly re-appearing after APK update.
     */
    private fun reconcileLauncherState() {
        try {
            val storedHidden = prefs.getBoolean(KEY_HIDE_LAUNCHER_ICON, false)
            val componentName = ComponentName(context.packageName, LAUNCHER_ALIAS_CLASS)
            val currentState = context.packageManager.getComponentEnabledSetting(componentName)

            val isActuallyDisabled = when (currentState) {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> true
                else -> false
            }

            // If preference and actual state mismatch, apply preference
            if (storedHidden != isActuallyDisabled) {
                applyLauncherVisibilityState(storedHidden)
            }
        } catch (_: Throwable) {
            // Silently fail-open if reconciliation not possible
        }
    }

    var themeMode by mutableStateOf(prefs.getString("theme_mode", "system") ?: "system")
    /** Appearance values are normalized before publishing Compose state. */
    var uiStyle by mutableStateOf(com.kousei.kaorios.ui.theme.AppearancePreferences.read(prefs))
    // Mặc định là 'system' để theo ngôn ngữ máy
    var language by mutableStateOf(prefs.getString("language", "system") ?: "system")
    var isFallbackEnabled by mutableStateOf(prefs.getBoolean("fallback_enabled", false))

    /** Rung nhẹ khi chọn mục (tab, danh sách cài đặt, v.v.). */
    var isHapticEnabled by mutableStateOf(prefs.getBoolean(KEY_HAPTIC_ENABLED, true))

    /** Nguồn Toolbox-data: GitHub RAW mặc định, Keybox API riêng, hoặc URL tự nhập theo từng file. */
    var toolboxDataSource by mutableStateOf(prefs.getString(KEY_TOOLBOX_DATA_SOURCE, VALUE_TOOLBOX_DATA_RAW) ?: VALUE_TOOLBOX_DATA_RAW)
    var customToolboxDataUrls by mutableStateOf(loadCustomToolboxDataUrls())

    var avatarUpdateTrigger by mutableStateOf(0L)

    /** 0f..1f — giảm độ đục nền thẻ (0 = mặc định). */
    var cardDimAmount by mutableStateOf(prefs.getFloat(KEY_CARD_DIM, 0f).coerceIn(0f, 1f))
    /** 0f..1f — độ làm mờ (blur) hình nền ứng dụng. */
    var wallpaperDimAmount by mutableStateOf(prefs.getFloat(KEY_WALLPAPER_DIM, 0f).coerceIn(0f, 1f))

    var wallpaperUpdateTrigger by mutableStateOf(0L)

    /**
     * Ở Gradient mode: khi tắt, card sẽ dùng nền đặc trắng/đen (giống Floating) — nền app vẫn gradient.
     * Mặc định BẬT để card có tông gradient rõ.
     */
    var isGradientCardsEnabled by mutableStateOf(prefs.getBoolean(KEY_GRADIENT_CARDS, true))

    /**
     * Layout tab Home khi UI Floating / Gradient: OxygenOS (mặc định) hoặc HyperOS (nền gradient cố định + card scroll).
     */
    var homeAboutLayout by mutableStateOf(prefs.getString(KEY_HOME_ABOUT_LAYOUT, VALUE_HOME_ABOUT_OXYGEN) ?: VALUE_HOME_ABOUT_OXYGEN)

    /** Trigger để recompose khi user import hero image mới. */
    var heroImageUpdateTrigger by mutableStateOf(0L)

    /** Tên thiết bị custom user đặt; chuỗi rỗng = dùng marketname từ framework. */
    var customDeviceName by mutableStateOf(prefs.getString(KEY_CUSTOM_DEVICE_NAME, "") ?: "")

    /** Trigger để recompose khi user import hero video mới. Được lưu vào prefs để persist sau khi restart app. */
    var heroVideoUpdateTrigger by mutableStateOf(prefs.getLong(KEY_HERO_VIDEO_TRIGGER, 0L))

    /** Ẩn icon avatar/logo ở hero card (user chọn; mặc định: hiển thị). */
    var isAvatarIconHidden by mutableStateOf(prefs.getBoolean(KEY_AVATAR_HIDDEN, false))

    /** Dòng chữ phụ dưới tên thiết bị ở hero card; rỗng = "Mod by HzzMonet" mặc định. */
    var customHeroSubtitle by mutableStateOf(prefs.getString(KEY_HERO_SUBTITLE, "") ?: "")

    var isLauncherIconHidden by mutableStateOf(prefs.getBoolean(KEY_HIDE_LAUNCHER_ICON, false))
        private set

    fun saveLauncherIconHidden(hidden: Boolean): Boolean {
        val applied = applyLauncherVisibilityState(hidden)
        if (applied) {
            isLauncherIconHidden = hidden
            prefs.edit().putBoolean(KEY_HIDE_LAUNCHER_ICON, hidden).apply()
        }
        return applied
    }

    /**
     * Apply launcher alias visibility state to PackageManager.
     * Safe for randomized applicationId: uses stable namespace component class.
     */
    private fun applyLauncherVisibilityState(hidden: Boolean): Boolean {
        return try {
            // Launcher alias class is always in the manifest namespace, not runtime applicationId
            val componentName = ComponentName(context.packageName, LAUNCHER_ALIAS_CLASS)
            val newState = if (hidden) {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
            context.packageManager.setComponentEnabledSetting(
                componentName,
                newState,
                PackageManager.DONT_KILL_APP
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun getAvatarFile(): File {
        return File(context.filesDir, "custom_avatar.jpg")
    }

    fun getWallpaperFile(): File {
        return File(context.filesDir, "app_wallpaper.jpg")
    }

    /** Ảnh nền custom cho Hero card ở Home (floating / gradient). Có drawable `home_hero` làm fallback. */
    fun getHeroImageFile(): File {
        return File(context.filesDir, "home_hero_custom.jpg")
    }

    /** Video nền custom cho Hero card. */
    fun getHeroVideoFile(): File {
        return File(context.filesDir, "home_hero_custom.mp4")
    }

    fun notifyAvatarUpdated() {
        avatarUpdateTrigger = System.currentTimeMillis()
    }

    fun notifyWallpaperUpdated() {
        wallpaperUpdateTrigger = System.currentTimeMillis()
    }

    fun notifyHeroImageUpdated() {
        heroImageUpdateTrigger = System.currentTimeMillis()
    }

    fun notifyHeroVideoUpdated() {
        val newTrigger = System.currentTimeMillis()
        heroVideoUpdateTrigger = newTrigger
        prefs.edit().putLong(KEY_HERO_VIDEO_TRIGGER, newTrigger).apply()
    }

    fun clearHeroImage() {
        getHeroImageFile().delete()
        getHeroVideoFile().delete()
        prefs.edit().remove(KEY_HERO_VIDEO_TRIGGER).apply()
        notifyHeroImageUpdated()
        heroVideoUpdateTrigger = 0L
    }

    fun saveCustomDeviceName(value: String) {
        val trimmed = value.trim().take(80)
        customDeviceName = trimmed
        prefs.edit().putString(KEY_CUSTOM_DEVICE_NAME, trimmed).apply()
    }

    fun saveAvatarIconHidden(hidden: Boolean) {
        isAvatarIconHidden = hidden
        prefs.edit().putBoolean(KEY_AVATAR_HIDDEN, hidden).apply()
    }

    fun saveCustomHeroSubtitle(value: String) {
        val trimmed = value.trim().take(80)
        customHeroSubtitle = trimmed
        prefs.edit().putString(KEY_HERO_SUBTITLE, trimmed).apply()
    }

    fun saveCardDimAmount(value: Float) {
        val v = value.coerceIn(0f, 1f)
        cardDimAmount = v
        prefs.edit().putFloat(KEY_CARD_DIM, v).apply()
    }

    fun saveWallpaperDimAmount(value: Float) {
        val v = value.coerceIn(0f, 1f)
        wallpaperDimAmount = v
        prefs.edit().putFloat(KEY_WALLPAPER_DIM, v).apply()
    }

    fun saveGradientCardsEnabled(enabled: Boolean) {
        isGradientCardsEnabled = enabled
        prefs.edit().putBoolean(KEY_GRADIENT_CARDS, enabled).apply()
    }

    fun saveHomeAboutLayout(value: String) {
        val safe = when (value) {
            VALUE_HOME_ABOUT_OXYGEN, VALUE_HOME_ABOUT_HYPER_OS -> value
            else -> VALUE_HOME_ABOUT_OXYGEN
        }
        homeAboutLayout = safe
        prefs.edit().putString(KEY_HOME_ABOUT_LAYOUT, safe).apply()
    }

    fun clearWallpaperFile() {
        getWallpaperFile().delete()
        notifyWallpaperUpdated()
    }

    /** Reset wallpaper and appearance to the app defaults. */
    fun resetAppAppearanceToDefaults() {
        clearWallpaperFile()
        saveCardDimAmount(0f)
        saveWallpaperDimAmount(0f)
        saveUiStyle(VALUE_UI_STYLE_FLOATING)
    }

    fun saveThemeMode(mode: String) {
        themeMode = mode
        prefs.edit().putString("theme_mode", mode).apply()
    }

    fun saveLanguage(lang: String) {
        language = lang
        prefs.edit().putString("language", lang).apply()
    }

    fun saveFallbackEnabled(enabled: Boolean) {
        isFallbackEnabled = enabled
        prefs.edit().putBoolean("fallback_enabled", enabled).apply()
    }

    fun saveHapticEnabled(enabled: Boolean) {
        isHapticEnabled = enabled
        prefs.edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply()
    }

    fun saveToolboxDataSource(value: String) {
        toolboxDataSource = value
        prefs.edit().putString(KEY_TOOLBOX_DATA_SOURCE, value).apply()
    }

    fun saveCustomToolboxDataSources(urls: Map<String, String>): Boolean {
        val normalized = mutableMapOf<String, String>()
        for (fileName in TOOLBOX_DATA_FILES) {
            val url = urls[fileName].orEmpty().trim()
            if (url.isNotEmpty()) {
                if (!isValidHttpsUrl(url)) return false
                normalized[fileName] = url
            }
        }
        if (normalized.isEmpty()) return false

        customToolboxDataUrls = normalized
        toolboxDataSource = VALUE_TOOLBOX_DATA_CUSTOM
        prefs.edit().apply {
            putString(KEY_TOOLBOX_DATA_SOURCE, VALUE_TOOLBOX_DATA_CUSTOM)
            for (fileName in TOOLBOX_DATA_FILES) {
                val key = customToolboxDataUrlKey(fileName)
                normalized[fileName]?.let { putString(key, it) } ?: remove(key)
            }
        }.apply()
        return true
    }

    private fun loadCustomToolboxDataUrls(): Map<String, String> {
        val legacyBaseUrl = legacyCustomToolboxDataUrl(toolboxDataSource)
        return TOOLBOX_DATA_FILES.mapNotNull { fileName ->
            val value = prefs.getString(customToolboxDataUrlKey(fileName), null)
                ?: legacyBaseUrl?.plus(fileName)
            val valid = value?.let(::isValidHttpsUrl) == true
            if (valid && value != null) fileName to value else null
        }.toMap()
    }

    private fun isValidHttpsUrl(value: String): Boolean {
        val uri = Uri.parse(value)
        return uri.scheme == "https" &&
            !uri.host.isNullOrBlank() &&
            uri.query.isNullOrBlank() &&
            uri.fragment.isNullOrBlank()
    }

    fun saveUiStyle(value: String) {
        uiStyle = com.kousei.kaorios.ui.theme.AppearancePreferences.write(prefs, value)
    }

    companion object {
        fun resolveUiStyle(value: String?): String = com.kousei.kaorios.ui.theme.UiStyle.resolve(value)

        /** Stable launcher alias component class (manifest namespace, not runtime applicationId). */
        private const val LAUNCHER_ALIAS_CLASS = "com.kousei.kaorios.LauncherAlias"

        private const val KEY_CARD_DIM = "card_dim_amount"
        private const val KEY_WALLPAPER_DIM = "wallpaper_dim_amount"
        private const val KEY_GRADIENT_CARDS = "gradient_cards_enabled"
        private const val KEY_HAPTIC_ENABLED = "haptic_selection_enabled"
        private const val KEY_CUSTOM_DEVICE_NAME = "custom_device_name"
        private const val KEY_HERO_SUBTITLE = "custom_hero_subtitle"
        private const val KEY_AVATAR_HIDDEN = "avatar_icon_hidden"
        private const val KEY_HIDE_LAUNCHER_ICON = "hide_launcher_icon"
        private const val KEY_HERO_VIDEO_TRIGGER = "hero_video_trigger"

        const val KEY_TOOLBOX_DATA_SOURCE = "toolbox_data_source"
        const val VALUE_TOOLBOX_DATA_RAW = "raw"
        const val VALUE_TOOLBOX_DATA_CUSTOM = "custom"
        /** Chỉ để đọc cấu hình thử nghiệm đã lưu ở bản trước. */
        const val VALUE_TOOLBOX_DATA_CUSTOM_PREFIX = "custom:"

        val TOOLBOX_DATA_FILES = listOf(
            "Keybox.xml",
            "Pif-props.json",
            "app-props.json",
            "device-model.json"
        )

        fun isCustomToolboxDataSource(value: String): Boolean =
            value == VALUE_TOOLBOX_DATA_CUSTOM || value.startsWith(VALUE_TOOLBOX_DATA_CUSTOM_PREFIX)

        fun legacyCustomToolboxDataUrl(value: String): String? =
            value.takeIf { it.startsWith(VALUE_TOOLBOX_DATA_CUSTOM_PREFIX) }
                ?.removePrefix(VALUE_TOOLBOX_DATA_CUSTOM_PREFIX)

        private fun customToolboxDataUrlKey(fileName: String) =
            "custom_toolbox_data_url_$fileName"

        const val KEY_UI_STYLE = "ui_style"
        const val KEY_UI_STYLE_MIGRATED_V2 = "ui_style_migrated_v2"
        const val VALUE_UI_STYLE_MD3 = "md3"
        const val VALUE_UI_STYLE_FLOATING = "floating"
        const val VALUE_UI_STYLE_GRADIENT = "gradient"
        const val VALUE_UI_STYLE_LIQUID_GLASS = "liquid_glass"

        const val KEY_HOME_ABOUT_LAYOUT = "home_about_layout"
        const val VALUE_HOME_ABOUT_OXYGEN = "oxygen"
        const val VALUE_HOME_ABOUT_HYPER_OS = "hyper_os"
    }
}
