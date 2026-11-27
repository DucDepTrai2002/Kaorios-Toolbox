package com.kousei.kaorios.ui.screens

import android.content.Context
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.data.FrameworkSettingsHelper
import com.kousei.kaorios.system.SystemManager

/**
 * Kiểu nội dung dialog info (không hiển thị tên key Settings.Global).
 */
internal enum class FeatureInfoKind {
    PIF_GMS,
    PIF_VENDING,
    KEYBOX_ENABLED,
    KEYBOX_APPLY_ALL,
    PHOTOS,
    GAME_JSON_PACKAGES,
    SECURE_FLAG,
    ROTATION_SUGGESTIONS,
    SHOW_TOUCHES,
}

/** Trường PIF áp cho GMS — khớp PlayIntegritySpoofService. */
private val PIF_FIELD_ORDER_GMS = listOf(
    "BRAND", "DEVICE", "DEVICE_INITIAL_SDK_INT", "FIRST_API_LEVEL", "FINGERPRINT", "ID",
    "MANUFACTURER", "MODEL", "PRODUCT", "RELEASE", "SECURITY_PATCH",
    "TAGS", "TYPE",
)

/** Trường PIF áp cho Play Store — giữ RELEASE nguyên bản. */
private val PIF_FIELD_ORDER_VENDING = listOf(
    "BRAND", "DEVICE", "DEVICE_INITIAL_SDK_INT", "FIRST_API_LEVEL", "FINGERPRINT", "ID",
    "MANUFACTURER", "MODEL", "PRODUCT", "SECURITY_PATCH",
    "TAGS", "TYPE",
)

/** Khớp `packagesToChangeRecentPixel` + map trong propsapi (điện thoại / tablet). */
private object PixelHardcoded {
    val PACKAGES_RECENT_PIXEL = listOf(
        "com.amazon.avod.thirdpartyclient",
        "com.android.chrome",
        "com.breel.wallpapers20",
        "com.disney.disneyplus",
        "com.netflix.mediaclient",
        "com.google.android.aicore",
        "com.google.android.apps.accessibility.magnifier",
        "com.google.android.apps.aiwallpapers",
        "com.google.android.apps.bard",
        "com.google.android.apps.customization.pixel",
        "com.google.android.apps.emojiwallpaper",
        "com.google.android.apps.pixel.agent",
        "com.google.android.apps.pixel.creativeassistant",
        "com.google.android.apps.pixel.nowplaying",
        "com.google.android.apps.pixel.psi",
        "com.google.android.apps.pixel.subzero",
        "com.google.android.apps.pixel.support",
        "com.google.android.apps.privacy.wildlife",
        "com.google.android.apps.subscriptions.red",
        "com.google.android.apps.wallpaper",
        "com.google.android.apps.wallpaper.pixel",
        "com.google.android.apps.weather",
        "com.google.android.googlequicksearchbox",
        "com.google.android.pcs",
        "com.google.android.wallpaper.effects",
        "com.google.pixel.livewallpaper",
        "com.microsoft.android.smsorganizer",
        "com.nhs.online.nhsonline",
        "com.nothing.smartcenter",
        "com.realme.link",
        "in.startv.hotstar",
        "jp.id_credit_sp2.android",
    )

    val GENERIC_PROPS = listOf(
        "TYPE" to "user",
        "TAGS" to "release-keys",
    )

    val RECENT_PHONE_PROPS = listOf(
        "BRAND" to "google",
        "BOARD" to "mustang",
        "MANUFACTURER" to "Google",
        "DEVICE" to "mustang",
        "PRODUCT" to "mustang",
        "HARDWARE" to "mustang",
        "MODEL" to "Pixel 10 Pro XL",
        "ID" to "CP1A.260305.018",
        "FINGERPRINT" to "google/mustang/mustang:16/CP1A.260305.018/14887507:user/release-keys",
    )

    val TABLET_PROPS = listOf(
        "BRAND" to "google",
        "BOARD" to "tangorpro",
        "MANUFACTURER" to "Google",
        "DEVICE" to "tangorpro",
        "PRODUCT" to "tangorpro",
        "HARDWARE" to "tangorpro",
        "MODEL" to "Pixel Tablet",
        "ID" to "CP1A.260305.018",
        "FINGERPRINT" to "google/tangorpro/tangorpro:16/CP1A.260305.018/14887507:user/release-keys",
    )
}

private val PACKAGES_MEIZU = listOf(
    "cmccwm.mobilemusic",
    "cn.kuwo.player",
    "com.hihonor.cloudmusic",
    "com.kugou.android.lite",
    "com.kugou.android",
    "com.meizu.media.music",
    "com.netease.cloudmusic",
    "com.tencent.qqmusic",
)

private val MEIZU_PROPS = listOf(
    "BRAND" to "meizu",
    "MANUFACTURER" to "Meizu",
    "DEVICE" to "m1892",
    "DISPLAY" to "Flyme",
    "PRODUCT" to "meizu_16thPlus_CN",
    "MODEL" to "meizu 16th Plus",
)

private val MESSENGER_PROPS = listOf(
    "BRAND" to "Samsung",
    "DEVICE" to "Galaxy S24 Ultra",
    "MANUFACTURER" to "Samsung",
    "MODEL" to "SM-S928B",
    "FINGERPRINT" to "samsung/SM-S928B/SM-S928B:14/UP1A.231005.007/20240225:user/release-keys",
    "PRODUCT" to "SM-S928B",
)

/** Khớp `propsToChangeGooglePhotos` trong [com.kousei.framework.AttestationPIF.PixelPropsUtils]. */
private val GOOGLE_PHOTOS_PIXEL_XL_PROPS = listOf(
    "BRAND" to "google",
    "MANUFACTURER" to "Google",
    "DEVICE" to "marlin",
    "PRODUCT" to "marlin",
    "HARDWARE" to "marlin",
    "ID" to "QP1A.191005.007.A3",
    "MODEL" to "Pixel XL",
    "FINGERPRINT" to "google/marlin/marlin:10/QP1A.191005.007.A3/5972272:user/release-keys",
)

private fun propsLines(pairs: List<Pair<String, String>>): String =
    pairs.joinToString("\n") { "${it.first}=${it.second}" }

private fun pifSubsetLines(map: Map<String, String>, order: List<String>): List<String> =
    order.mapNotNull { key ->
        map[key]?.trim()?.takeIf { it.isNotEmpty() }?.let { value -> "$key=$value" }
    }

/**
 * Nội dung dialog: package name(s) phía trên, cấu hình phía dưới; không chứa tên key Global.
 */
internal fun buildFeatureToggleInfoText(
    context: Context,
    systemManager: SystemManager,
    kind: FeatureInfoKind,
): String {
    return when (kind) {
        FeatureInfoKind.PIF_GMS -> {
            val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_PIF_CONFIG, null).orEmpty()
            val map = FrameworkSettingsHelper.parsePifConfigToMap(raw)
            val lines = pifSubsetLines(map, PIF_FIELD_ORDER_GMS)
            buildString {
                append("com.google.android.gms")
                append("\n\n")
                if (lines.isEmpty()) {
                    append(context.getString(R.string.fw_feature_info_pif_empty))
                } else {
                    append(lines.joinToString("\n"))
                }
            }
        }
        FeatureInfoKind.PIF_VENDING -> {
            val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_PIF_CONFIG, null).orEmpty()
            val map = FrameworkSettingsHelper.parsePifConfigToMap(raw)
            val lines = pifSubsetLines(map, PIF_FIELD_ORDER_VENDING)
            buildString {
                append("com.android.vending")
                append("\n\n")
                if (lines.isEmpty()) {
                    append(context.getString(R.string.fw_feature_info_pif_empty))
                } else {
                    append(lines.joinToString("\n"))
                }
            }
        }
        FeatureInfoKind.KEYBOX_ENABLED ->
            context.getString(R.string.fw_feature_info_keybox_enabled_only)
        FeatureInfoKind.KEYBOX_APPLY_ALL ->
            context.getString(R.string.fw_feature_info_keybox_apply_only)
        FeatureInfoKind.PHOTOS -> buildString {
            append("com.google.android.apps.photos")
            append("\n\n")
            append(propsLines(PixelHardcoded.GENERIC_PROPS))
            append("\n")
            append(propsLines(GOOGLE_PHOTOS_PIXEL_XL_PROPS))
        }
        FeatureInfoKind.GAME_JSON_PACKAGES -> {
            val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_GAMEPROPS_JSON, null).orEmpty()
            val entries = FrameworkSettingsHelper.tryParseGamePropsJson(raw) ?: emptyList()
            if (entries.isEmpty()) {
                context.getString(R.string.fw_feature_info_game_no_packages)
            } else {
                entries.map { it.packageName }.sorted().joinToString("\n")
            }
        }
        FeatureInfoKind.SECURE_FLAG ->
            context.getString(R.string.fw_secure_flag_info)
        FeatureInfoKind.ROTATION_SUGGESTIONS ->
            context.getString(R.string.fw_hide_rotation_suggestions_info)
        FeatureInfoKind.SHOW_TOUCHES ->
            context.getString(R.string.fw_show_touches_info)
    }
}
