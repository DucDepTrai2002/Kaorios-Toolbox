package com.kousei.framework;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.ActivityThread;
import android.app.usage.StorageStatsManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.storage.StorageManager;
import android.provider.Settings;

import org.json.JSONObject;
import org.lsposed.lsparanoid.Obfuscate;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Obfuscate
public class KaoriosFramework {

    public static final String KAORIOS_TARGET_TXT = "kaorios_target_txt";

    public static final String FRAMEWORK_VERSION = "2.0.6.2";
    public static final String KAORIOS_TIME = "kaorios_time";
    public static final String KAORIOS_SPOOF_PHOTOS = "kaorios_spoof_photos";
    public static final String KAORIOS_SECURE_FLAG = "kaorios_secure_flag";
    public static final String KAORIOS_FAKEGAPPS_SPOOF = "kaorios_fakegapps_spoof";
    public static final String KAORIOS_HIDE_DEV = "kaorios_hide_devlist";
    public static final String KAORIOS_HIDE_APP_WORK = "kaorios_hide_app_work";
    public static final String KAORIOS_HIDE_DEV_WORK = "kaorios_hide_dev_work";
    public static final String KAORIOS_SECURE_FLAG_WORK = "kaorios_secure_flag_work";

    public static final String KAORIOS_SPOOF_NETFLIX = "kaorios_spoof_netflix";
    public static final String KAORIOS_SPOOF_DISNEY_PLUS = "kaorios_spoof_disney_plus";
    public static final String KAORIOS_SPOOF_MESSENGER_CHATHEAD = "kaorios_spoof_messenger_chathead";
    public static final String KAORIOS_SPOOF_PIXEL_APPS = "kaorios_spoof_pixel_apps";
    public static final String KAORIOS_SPOOF_GAMEPROPS = "kaorios_spoof_gameprops";
    public static final String KAORIOS_GAMEPROPS_JSON = "kaorios_gameprops_json";
    public static final String KAORIOS_PIF_CONFIG = "kaorios_pif_json";
    public static final String KAORIOS_KEYBOX_XML = "kaorios_keybox_xml";
    public static final String PROP_RO_BOOT_VBMETA_DIGEST = "ro.boot.vbmeta.digest";
    public static final String KAORIOS_SPOOF_MEIZU_MUSIC = "kaorios_spoof_meizu_music";
    public static final String KAORIOS_KEYBOX_ENABLED = "kaorios_keybox_enabled";
    public static final String KAORIOS_KEYBOX_APPLY_ALL = "kaorios_keybox_apply_all";
    public static final String KAORIOS_KEYBOX_APPLY_ALL_MODE = "kaorios_keybox_apply_all_mode";
    public static final String KAORIOS_KEYBOX_ACTIVE_PROFILE = "kaorios_keybox_active_profile";
    public static final String KAORIOS_KEYBOX_HW_XML = "kaorios_keybox_hw_xml";
    public static final String KAORIOS_KEYBOX_RKP_XML = "kaorios_keybox_rkp_xml";
    public static final String KAORIOS_ALWAYS_STRONG = "kaorios_always_strong";
    public static final String KAORIOS_SECURITY_PATCH = "kaorios_security_patch";

    // Attestation transport. These four keys are dual-homed: Kaorios writes each one to
    // Settings.Secure under its Evolution-X name and to Settings.Global under the legacy
    // name, and the framework reads Secure first. Everything else stays Global-only.
    public static final String SECURE_SPOOF_TRICKYSTORE_TARGET = "spoof_trickystore_target";
    public static final String SECURE_SPOOF_TRICKYSTORE_KEYBOX = "spoof_trickystore_keybox";
    public static final String SECURE_SPOOF_TRICKYSTORE_PATCH = "spoof_trickystore_patch";
    public static final String SECURE_SPOOF_PIF_CONFIG = "spoof_pif_config";
    public static final String KAORIOS_SPOOF_GMS = "kaorios_spoof_gms";
    public static final String KAORIOS_SPOOF_VENDING = "kaorios_spoof_vending";
    /** Settings.Global: bật các tính năng nâng cao dùng chung giữa app và framework. */
    public static final String KAORIOS_ADVANCED_FEATURES = "kaorios_advanced_features";
    public static final String KAORIOS_HIDE_DEVELOPER_STATUS_PACKAGES = "kaorios_hide_developer_status_packages";
    /** JSON config HMA (format HMA-OSS, configVersion=1) cho policy ẩn app caller-aware. */
    public static final String KAORIOS_HMA_CONFIG = "kaorios_hma_config";
    /** Settings.Secure: ẩn custom rom và root packages khỏi ứng dụng (1 = bật, 0 = tắt). */
    public static final String CUSTOM_ROM_HIDE = "custom_rom_hide";
    /** Settings.Secure: cấu hình spoof thiết bị theo từng app (định dạng pkg:ID). */
    public static final String PER_APPS_DEVICE_SPOOF = "per_apps_device_spoof";
    /** Settings.Secure: bật/tắt spoof thiết bị theo từng app (1 = bật, 0 = tắt). */
    public static final String PER_APPS_DEVICE_SPOOF_ENABLED = "per_apps_device_spoof_enabled";
    /** Settings.Secure: danh sách custom spoof profiles json. */
    public static final String CUSTOM_SPOOF_PROFILES = "custom_spoof_profiles";
    /** Settings.Secure: 1 = show rotation suggestions (default), 0 = hide. */
    public static final String SHOW_ROTATION_SUGGESTIONS = "show_rotation_suggestions";
    /** Settings.System: 1 = show touch feedback, 0 = hide (default). */
    public static final String SHOW_TOUCHES = "show_touches";

    public static final String KAORIOS_MANAGER_PACKAGE = "kaorios_manager_package";
    public static final String DEFAULT_MANAGER_PACKAGE = "com.kousei.kaorios";
    public static final String AWEYUKI_MANAGER_PACKAGE = "com.hzzmonet.aweyuki";

    private static volatile String sManagerPackage = DEFAULT_MANAGER_PACKAGE;

    private static final Object sCachedGlobalNull = new Object();
    private static final Object sCacheMiss = new Object();
    private static final Object sSettingsCacheLock = new Object();

    private static final Map<String, Object> sGlobalStringCache = new HashMap<>();
    private static final Map<String, Object> sSystemStringCache = new HashMap<>();
    private static final Map<String, Object> sSecureStringCache = new HashMap<>();

    private static String sGlobalCacheEpoch = null;

    // --- THROTTLE CACHE ---
    private static final AtomicLong sLastEpochCheckTime = new AtomicLong(0);
    private static final long EPOCH_CHECK_INTERVAL_MS = 2000;

    public static class HideConfig {
        public final boolean hideDev;
        public final boolean hideApp;
        public HideConfig(boolean hideDev, boolean hideApp) {
            this.hideDev = hideDev;
            this.hideApp = hideApp;
        }
    }
    private static final Map<String, HideConfig> sParsedHideCache = new HashMap<>();
    private static boolean sHideCacheParsed = false;

    private static final Object sInstalledAppsLock = new Object();
    private static volatile InstalledAppsSnapshot sInstalledAppsCache = null;

    public static final class InstalledAppEntry {
        public final String packageName;
        public final String appLabel;
        public final boolean isSystemApp;

        public InstalledAppEntry(String packageName, String appLabel, boolean isSystemApp) {
            this.packageName = packageName != null ? packageName : "";
            this.appLabel = appLabel != null ? appLabel : this.packageName;
            this.isSystemApp = isSystemApp;
        }
    }

    public static final class InstalledAppsSnapshot {
        public final List<InstalledAppEntry> userApps;
        public final List<InstalledAppEntry> systemApps;
        public final long generatedAtMillis;

        private InstalledAppsSnapshot(
                List<InstalledAppEntry> userApps,
                List<InstalledAppEntry> systemApps,
                long generatedAtMillis
        ) {
            this.userApps = userApps != null ? userApps : Collections.<InstalledAppEntry>emptyList();
            this.systemApps = systemApps != null ? systemApps : Collections.<InstalledAppEntry>emptyList();
            this.generatedAtMillis = generatedAtMillis;
        }

        public static InstalledAppsSnapshot empty() {
            return new InstalledAppsSnapshot(
                    Collections.<InstalledAppEntry>emptyList(),
                    Collections.<InstalledAppEntry>emptyList(),
                    0L
            );
        }
    }

    public static HideConfig getHideConfig(ContentResolver cr, String packageName) {
        if (cr == null || packageName == null || packageName.isEmpty()) {
            return new HideConfig(false, false);
        }

        refreshGlobalCachesIfNeeded(cr);

        synchronized (sSettingsCacheLock) {
            if (!sHideCacheParsed) {
                sParsedHideCache.clear();

                String jsonStr;
                Object cachedObj = peekCachedString(sGlobalStringCache, KAORIOS_HIDE_DEV);
                if (cachedObj == sCacheMiss) {
                    jsonStr = getGlobalString(cr, KAORIOS_HIDE_DEV);
                } else {
                    jsonStr = (String) cachedObj;
                }

                if (jsonStr != null && !jsonStr.trim().isEmpty()) {
                    try {
                        jsonStr = jsonStr.trim();
                        if (jsonStr.startsWith("{")) {
                            JSONObject root = new JSONObject(jsonStr);
                            Iterator<String> keys = root.keys();
                            while (keys.hasNext()) {
                                String pkg = keys.next();
                                if (pkg == null || pkg.trim().isEmpty()) continue;

                                JSONObject cfg = root.optJSONObject(pkg);
                                if (cfg != null) {
                                    sParsedHideCache.put(pkg, new HideConfig(
                                            cfg.optBoolean("hidedev", false),
                                            cfg.optBoolean("hideapp", false)
                                    ));
                                }
                            }
                        } else {
                            String[] pkgs = jsonStr.split(",");
                            if (pkgs != null) {
                                for (String p : pkgs) {
                                    if (p != null && !p.trim().isEmpty()) {
                                        sParsedHideCache.put(p.trim(), new HideConfig(true, true));
                                    }
                                }
                            }
                        }
                    } catch (Throwable t) {
                    }
                }
                sHideCacheParsed = true;
            }

            HideConfig cfg = sParsedHideCache.get(packageName);
            return cfg != null ? cfg : new HideConfig(false, false);
        }
    }

    public static String readGamePropsJsonString(ContentResolver cr) {
        if (cr == null) return "";
        return getGlobalString(cr, KAORIOS_GAMEPROPS_JSON, "");
    }

    public static String readPifConfigString(ContentResolver cr) {
        if (cr == null) return "";
        return getGlobalString(cr, KAORIOS_PIF_CONFIG, "");
    }

    public static String readHideListJson(ContentResolver cr) {
        if (cr == null) return "";
        return getGlobalString(cr, KAORIOS_HIDE_DEV, "");
    }

    public static boolean isHideDevWorking(ContentResolver cr) {
        if (cr == null) return false;
        return getGlobalBoolean(cr, KAORIOS_HIDE_DEV_WORK, false);
    }

    public static boolean isHideAppWorking(ContentResolver cr) {
        if (cr == null) return false;
        return getGlobalBoolean(cr, KAORIOS_HIDE_APP_WORK, false);
    }

    public static boolean isSecureFlagWorking(ContentResolver cr) {
        if (cr == null) return false;
        return getGlobalBoolean(cr, KAORIOS_SECURE_FLAG_WORK, false);
    }

    public static boolean isKeyboxKeystoreSpoofEnabled(ContentResolver cr) {
        if (cr == null) return false;
        return getGlobalBoolean(cr, KAORIOS_KEYBOX_ENABLED, false);
    }

    public static boolean isKeyboxApplyToAllPackages(ContentResolver cr) {
        if (cr == null) return false;
        return getGlobalBoolean(cr, KAORIOS_KEYBOX_APPLY_ALL, true);
    }

    public static boolean isSpoofGmsEnabled(ContentResolver cr) {
        if (cr == null) return true;
        return getGlobalBoolean(cr, KAORIOS_SPOOF_GMS, true);
    }

    public static boolean isSpoofVendingEnabled(ContentResolver cr) {
        if (cr == null) return true;
        return getGlobalBoolean(cr, KAORIOS_SPOOF_VENDING, true);
    }

    public static boolean isSpoofGamePropsEnabled(ContentResolver cr) {
        if (cr == null) return true;
        return getGlobalBoolean(cr, KAORIOS_SPOOF_GAMEPROPS, true);
    }

    public static String getKeyboxApplyToAllModeRaw(ContentResolver cr) {
        if (cr == null) return "gen";
        String v = getGlobalString(cr, KAORIOS_KEYBOX_APPLY_ALL_MODE, "gen");
        if (v == null || v.trim().isEmpty()) return "gen";
        String t = v.trim().toLowerCase(Locale.US);
        if ("auto".equals(t) || "leaf".equals(t) || "gen".equals(t)) return t;
        return "gen";
    }

    public static String getKeyboxActiveProfile(ContentResolver cr) {
        if (cr == null) return "hw";
        String v = getGlobalString(cr, KAORIOS_KEYBOX_ACTIVE_PROFILE, "hw");
        if (v == null || v.trim().isEmpty()) return "hw";
        return "rkp".equalsIgnoreCase(v.trim()) ? "rkp" : "hw";
    }

    public static String getKeyboxHwXml(ContentResolver cr) {
        if (cr == null) return "";
        return getGlobalString(cr, KAORIOS_KEYBOX_HW_XML, "");
    }

    public static String getKeyboxRkpXml(ContentResolver cr) {
        if (cr == null) return "";
        return getGlobalString(cr, KAORIOS_KEYBOX_RKP_XML, "");
    }

    public static String normalizeSecurityPatchToApiForm(ContentResolver cr) {
        if (cr == null) return securityPatchTodayOrDevice();
        String raw = getGlobalString(cr, KAORIOS_SECURITY_PATCH, "");
        if (raw == null || raw.trim().isEmpty()) return securityPatchTodayOrDevice();
        return securityPatchStoredToApiForm(raw.trim());
    }

    public static String getSecurityPatchLevel(ContentResolver cr) {
        if (cr == null) return securityPatchTodayOrDevice();
        return normalizeSecurityPatchToApiForm(cr);
    }

    private static final DateTimeFormatter BASIC_ISO_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private static String securityPatchTodayOrDevice() {
        try {
            LocalDate now = LocalDate.now(ZoneId.systemDefault());
            return String.format(Locale.US, "%04d-%02d-%02d",
                    now.getYear(), now.getMonthValue(), now.getDayOfMonth());
        } catch (Throwable t) {
            return securityPatchDeviceFallback();
        }
    }

    private static String securityPatchDeviceFallback() {
        try {
            String p = Build.VERSION.SECURITY_PATCH;
            if (p != null && !p.trim().isEmpty()) return p.trim();
        } catch (Throwable ignored) {
        }
        return "2026-03-01";
    }

    private static boolean isValidYyyyMmDdDigits(String eightDigits) {
        if (eightDigits == null || eightDigits.length() != 8) return false;
        try {
            LocalDate.parse(eightDigits, BASIC_ISO_DATE);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    public static String securityPatchStoredToApiForm(String raw) {
        if (raw == null || raw.trim().isEmpty()) return securityPatchTodayOrDevice();
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits == null || digits.length() < 8) return securityPatchTodayOrDevice();
        String eight = digits.substring(0, 8);
        if (!isValidYyyyMmDdDigits(eight)) return securityPatchTodayOrDevice();
        try {
            LocalDate ld = LocalDate.parse(eight, BASIC_ISO_DATE);
            return String.format(Locale.US, "%04d-%02d-%02d",
                    ld.getYear(), ld.getMonthValue(), ld.getDayOfMonth());
        } catch (Throwable t) {
            return securityPatchTodayOrDevice();
        }
    }

    public static InstalledAppsSnapshot getInstalledAppsSnapshot() {
        return getInstalledAppsSnapshot(false);
    }

    public static InstalledAppsSnapshot getInstalledAppsSnapshot(boolean forceRefresh) {
        try {
            return getInstalledAppsSnapshot(ActivityThread.currentApplication(), forceRefresh);
        } catch (Throwable t) {
            return InstalledAppsSnapshot.empty();
        }
    }

    public static InstalledAppsSnapshot getInstalledAppsSnapshot(Context context, boolean forceRefresh) {
        if (context == null) return InstalledAppsSnapshot.empty();
        synchronized (sInstalledAppsLock) {
            if (!forceRefresh && sInstalledAppsCache != null) return sInstalledAppsCache;
            InstalledAppsSnapshot snapshot = scanInstalledApps(context);
            if (snapshot != null) sInstalledAppsCache = snapshot;
            return snapshot != null ? snapshot : InstalledAppsSnapshot.empty();
        }
    }

    public static void clearInstalledAppsCache() {
        sInstalledAppsCache = null;
    }

    private static InstalledAppsSnapshot scanInstalledApps(Context context) {
        if (context == null) return InstalledAppsSnapshot.empty();
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return InstalledAppsSnapshot.empty();

            List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS);
            if (apps == null) return InstalledAppsSnapshot.empty();

            ArrayList<InstalledAppEntry> userApps = new ArrayList<>();
            ArrayList<InstalledAppEntry> systemApps = new ArrayList<>();

            for (ApplicationInfo info : apps) {
                if (info == null || info.packageName == null || info.packageName.isEmpty()) continue;
                boolean isSystemApp = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        || (info.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                String label = info.packageName;
                try {
                    CharSequence loaded = info.loadLabel(pm);
                    if (loaded != null) {
                        String trimmed = loaded.toString().trim();
                        if (!trimmed.isEmpty()) label = trimmed;
                    }
                } catch (Throwable ignored) {}

                InstalledAppEntry entry = new InstalledAppEntry(info.packageName, label, isSystemApp);
                if (isSystemApp) {
                    systemApps.add(entry);
                } else {
                    userApps.add(entry);
                }
            }

            sortInstalledApps(userApps);
            sortInstalledApps(systemApps);

            return new InstalledAppsSnapshot(
                    Collections.unmodifiableList(new ArrayList<>(userApps)),
                    Collections.unmodifiableList(new ArrayList<>(systemApps)),
                    System.currentTimeMillis()
            );
        } catch (Throwable t) {
            return InstalledAppsSnapshot.empty();
        }
    }

    private static void sortInstalledApps(List<InstalledAppEntry> apps) {
        if (apps == null || apps.isEmpty()) return;
        Collections.sort(apps, new Comparator<InstalledAppEntry>() {
            @Override
            public int compare(InstalledAppEntry left, InstalledAppEntry right) {
                if (left == null && right == null) return 0;
                if (left == null) return 1;
                if (right == null) return -1;

                String labelLeft = left.appLabel != null ? left.appLabel : "";
                String labelRight = right.appLabel != null ? right.appLabel : "";

                int byLabel = labelLeft.compareToIgnoreCase(labelRight);
                if (byLabel != 0) return byLabel;

                String pkgLeft = left.packageName != null ? left.packageName : "";
                String pkgRight = right.packageName != null ? right.packageName : "";
                return pkgLeft.compareToIgnoreCase(pkgRight);
            }
        });
    }

    public static String getFrameworkVersion() {
        return FRAMEWORK_VERSION;
    }

    public static String getFrameworkStatus() {
        return "Framework version: " + getFrameworkVersion() + "\n";
    }

    public static String sanitizeKeyboxXml(String xml) {
        if (xml == null) return "";
        try {
            return android.security.kaorios.KeyBoxManager.sanitizeXml(xml);
        } catch (Throwable t) {
            return xml;
        }
    }

    private static void refreshGlobalCachesIfNeeded(ContentResolver cr) {
        if (cr == null) return;

        long now = SystemClock.elapsedRealtime();
        long last = sLastEpochCheckTime.get();

        if (now - last < EPOCH_CHECK_INTERVAL_MS) {
            return;
        }

        if (!sLastEpochCheckTime.compareAndSet(last, now)) {
            return;
        }

        String epoch;
        try {
            epoch = Settings.Global.getString(cr, KAORIOS_TIME);
        } catch (Throwable t) {
            epoch = null;
        }
        if (epoch == null) epoch = "";

        synchronized (sSettingsCacheLock) {
            if (sGlobalCacheEpoch != null && sGlobalCacheEpoch.equals(epoch)) {
                return;
            }

            sGlobalCacheEpoch = epoch;
            if (sGlobalStringCache != null) sGlobalStringCache.clear();
            if (sSystemStringCache != null) sSystemStringCache.clear();
            if (sSecureStringCache != null) sSecureStringCache.clear();

            sHideCacheParsed = false;
            if (sParsedHideCache != null) sParsedHideCache.clear();
        }
    }

    private static Object peekCachedString(Map<String, Object> cacheMap, String name) {
        if (cacheMap == null || name == null) return sCacheMiss;
        synchronized (sSettingsCacheLock) {
            if (!cacheMap.containsKey(name)) {
                return sCacheMiss;
            }
            Object o = cacheMap.get(name);
            return o == sCachedGlobalNull ? null : o;
        }
    }

    private static void putCachedString(Map<String, Object> cacheMap, String name, String value) {
        if (cacheMap == null || name == null) return;
        synchronized (sSettingsCacheLock) {
            cacheMap.put(name, value != null ? value : sCachedGlobalNull);
        }
    }

    public static String getManagerPackage(ContentResolver cr) {
        if (cr == null) return sManagerPackage;
        try {
            String pkg = getGlobalString(cr, KAORIOS_MANAGER_PACKAGE, DEFAULT_MANAGER_PACKAGE);
            if (pkg != null && isValidPackageName(pkg)) {
                sManagerPackage = pkg;
                return pkg;
            }
        } catch (Throwable t) {
        }
        sManagerPackage = DEFAULT_MANAGER_PACKAGE;
        return DEFAULT_MANAGER_PACKAGE;
    }

    static void resetManagerPackageForTest() {
        sManagerPackage = DEFAULT_MANAGER_PACKAGE;
    }

    public static boolean isAweYukiManagerPackage(String packageName) {
        return AWEYUKI_MANAGER_PACKAGE.equals(packageName);
    }

    public static boolean isRecognizedManagerPackage(ContentResolver cr, String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        return isAweYukiManagerPackage(packageName) || getManagerPackage(cr).equals(packageName);
    }

    public static boolean isValidPackageName(String name) {
        if (name == null || name.isEmpty() || name.length() > 256) return false;
        return java.util.regex.Pattern.matches("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$", name);
    }

    public static ContentResolver obtainContentResolver() {
        try {
            Context ctx = ActivityThread.currentApplication();
            if (ctx == null) {
                ActivityThread thread = ActivityThread.currentActivityThread();
                if (thread != null) {
                    ctx = thread.getSystemContext();
                }
            }
            return ctx != null ? ctx.getContentResolver() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static String getKaoriosTimeToken(ContentResolver cr) {
        if (cr == null) return "";
        return getGlobalString(cr, KAORIOS_TIME, "");
    }

    // ========================================================================
    // --- KHỐI HÀM PARSER AN TOÀN (Xử lý Null và Chuỗi rỗng) ---
    // ========================================================================

    public static boolean parseKaoriosBoolean(String value, boolean def) {
        if (value == null) return def;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return def;
        return "1".equals(trimmed) || "true".equalsIgnoreCase(trimmed);
    }

    public static int parseKaoriosInt(String value, int def) {
        if (value == null) return def;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return def;
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static long parseKaoriosLong(String value, long def) {
        if (value == null) return def;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return def;
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static float parseKaoriosFloat(String value, float def) {
        if (value == null) return def;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return def;
        try {
            return Float.parseFloat(trimmed);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    // --- SYSTEM PROPERTIES ---
    public static String getProp(String key, String def) {
        if (key == null || key.isEmpty()) return def != null ? def : "";
        try {
            String out = SystemProperties.get(key, def);
            return out != null ? out : (def != null ? def : "");
        } catch (Throwable e) {
            return def != null ? def : "";
        }
    }

    public static void setProp(String key, String value) {
        if (key == null || key.isEmpty()) return;
        if (value == null) value = "";
        try {
            SystemProperties.set(key, value);
        } catch (Exception e) {
        }
    }

    // --- DEVICE INFO ---
    public static String getDeviceInfo(String type) {
        if (type == null || type.isEmpty()) return "Unknown";
        switch (type.toLowerCase(Locale.US)) {
            case "marketname":
                String marketName = getProp("ro.product.marketname", "");
                if (marketName == null || marketName.isEmpty()) marketName = getProp("ro.config.marketing_name", "");
                if (marketName == null || marketName.isEmpty()) return Build.MANUFACTURER + " " + Build.MODEL;
                return marketName;
            case "model": return Build.MODEL;
            case "manufacturer": return Build.MANUFACTURER;
            case "brand": return Build.BRAND;
            case "device": return Build.DEVICE;
            case "product": return Build.PRODUCT;
            case "hardware": return Build.HARDWARE;
            case "fingerprint": return Build.FINGERPRINT;
            case "android_ver": return Build.VERSION.RELEASE;
            case "sdk_int": return String.valueOf(Build.VERSION.SDK_INT);
            case "security_patch": return Build.VERSION.SECURITY_PATCH;
            case "kernel": return System.getProperty("os.version");
            case "serial": return Build.getSerial();
            default: return "Unknown";
        }
    }

    public static long getTotalRamBytes(Context ctx) {
        if (ctx == null) return 0L;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return 0L;
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            return info.totalMem;
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static long getAvailableRamBytes(Context ctx) {
        if (ctx == null) return 0L;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return 0L;
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            return info.availMem;
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static long getTotalStorageBytes(Context ctx) {
        if (ctx == null) return 0L;
        try {
            StorageStatsManager ssm = (StorageStatsManager) ctx.getSystemService(Context.STORAGE_STATS_SERVICE);
            if (ssm != null) return ssm.getTotalBytes(StorageManager.UUID_DEFAULT);
        } catch (Throwable ignored) {}
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            return stat.getBlockCountLong() * stat.getBlockSizeLong();
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static long getFreeStorageBytes(Context ctx) {
        if (ctx == null) return 0L;
        try {
            StorageStatsManager ssm = (StorageStatsManager) ctx.getSystemService(Context.STORAGE_STATS_SERVICE);
            if (ssm != null) return ssm.getFreeBytes(StorageManager.UUID_DEFAULT);
        } catch (Throwable ignored) {}
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            return stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
        } catch (Throwable t) {
            return 0L;
        }
    }

    // ========================================================================
    // --- KHỐI HÀM GET DỮ LIỆU ---
    // ========================================================================

    public static String getSystemString(ContentResolver cr, String name) {
        return getSystemString(cr, name, null);
    }

    public static String getSystemString(ContentResolver cr, String name, String def) {
        if (cr == null || name == null || name.isEmpty()) return def;
        refreshGlobalCachesIfNeeded(cr);

        Object cachedObj = peekCachedString(sSystemStringCache, name);
        if (cachedObj != sCacheMiss) {
            return cachedObj != null ? (String) cachedObj : def;
        }

        try {
            String val = Settings.System.getString(cr, name);
            putCachedString(sSystemStringCache, name, val);
            return val != null ? val : def;
        } catch (Throwable t) {
            return def;
        }
    }

    public static int getSystemInt(ContentResolver cr, String name, int def) {
        return parseKaoriosInt(getSystemString(cr, name, null), def);
    }

    public static long getSystemLong(ContentResolver cr, String name, long def) {
        return parseKaoriosLong(getSystemString(cr, name, null), def);
    }

    public static float getSystemFloat(ContentResolver cr, String name, float def) {
        return parseKaoriosFloat(getSystemString(cr, name, null), def);
    }

    public static boolean getSystemBoolean(ContentResolver cr, String name, boolean def) {
        return parseKaoriosBoolean(getSystemString(cr, name, null), def);
    }

    public static String getSecureString(ContentResolver cr, String name) {
        return getSecureString(cr, name, null);
    }

    public static String getSecureString(ContentResolver cr, String name, String def) {
        if (cr == null || name == null || name.isEmpty()) return def;
        refreshGlobalCachesIfNeeded(cr);

        Object cachedObj = peekCachedString(sSecureStringCache, name);
        if (cachedObj != sCacheMiss) {
            return cachedObj != null ? (String) cachedObj : def;
        }

        try {
            String val = Settings.Secure.getString(cr, name);
            putCachedString(sSecureStringCache, name, val);
            return val != null ? val : def;
        } catch (Throwable t) {
            return def;
        }
    }

    public static int getSecureInt(ContentResolver cr, String name, int def) {
        return parseKaoriosInt(getSecureString(cr, name, null), def);
    }

    public static long getSecureLong(ContentResolver cr, String name, long def) {
        return parseKaoriosLong(getSecureString(cr, name, null), def);
    }

    public static float getSecureFloat(ContentResolver cr, String name, float def) {
        return parseKaoriosFloat(getSecureString(cr, name, null), def);
    }

    public static boolean getSecureBoolean(ContentResolver cr, String name, boolean def) {
        return parseKaoriosBoolean(getSecureString(cr, name, null), def);
    }

    public static String getGlobalString(ContentResolver cr, String name) {
        return getGlobalString(cr, name, null);
    }

    public static String getGlobalString(ContentResolver cr, String name, String def) {
        if (cr == null || name == null || name.isEmpty()) return def;
        refreshGlobalCachesIfNeeded(cr);

        Object cachedObj = peekCachedString(sGlobalStringCache, name);
        if (cachedObj != sCacheMiss) {
            return cachedObj != null ? (String) cachedObj : def;
        }

        try {
            String val = Settings.Global.getString(cr, name);
            putCachedString(sGlobalStringCache, name, val);
            return val != null ? val : def;
        } catch (Throwable t) {
            return def;
        }
    }

    public static int getGlobalInt(ContentResolver cr, String name, int def) {
        return parseKaoriosInt(getGlobalString(cr, name, null), def);
    }

    public static long getGlobalLong(ContentResolver cr, String name, long def) {
        return parseKaoriosLong(getGlobalString(cr, name, null), def);
    }

    public static float getGlobalFloat(ContentResolver cr, String name, float def) {
        return parseKaoriosFloat(getGlobalString(cr, name, null), def);
    }

    public static boolean getGlobalBoolean(ContentResolver cr, String name, boolean def) {
        return parseKaoriosBoolean(getGlobalString(cr, name, null), def);
    }

    // ========================================================================
    // --- KHỐI HÀM PUT DỮ LIỆU ---
    // ========================================================================

    public static boolean updateKaoriosTime(ContentResolver cr) {
        if (cr == null) return false;
        try {
            long now = System.currentTimeMillis();
            long previous = 0L;
            try {
                String raw = Settings.Global.getString(cr, KAORIOS_TIME);
                if (raw != null) previous = Long.parseLong(raw.trim());
            } catch (Throwable ignored) {
            }
            String newEpoch = String.valueOf(Math.max(now, previous + 1L));
            boolean ok = Settings.Global.putString(cr, KAORIOS_TIME, newEpoch);

            if (ok) {
                synchronized (sSettingsCacheLock) {
                    sGlobalCacheEpoch = newEpoch;
                    if (sGlobalStringCache != null) sGlobalStringCache.clear();
                    if (sSystemStringCache != null) sSystemStringCache.clear();
                    if (sSecureStringCache != null) sSecureStringCache.clear();
                    sHideCacheParsed = false;
                    if (sParsedHideCache != null) sParsedHideCache.clear();

                    if (sGlobalStringCache != null) {
                        sGlobalStringCache.put(KAORIOS_TIME, newEpoch);
                    }
                }
            }
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean putSystemString(ContentResolver cr, String name, String value) {
        if (cr == null || name == null || name.isEmpty()) return false;
        String safeValue = value != null ? value : "";
        try {
            boolean ok = Settings.System.putString(cr, name, safeValue);
            if (ok) {
                updateKaoriosTime(cr);
                putCachedString(sSystemStringCache, name, safeValue);
            }
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean putSystemInt(ContentResolver cr, String name, int value) {
        return putSystemString(cr, name, String.valueOf(value));
    }

    public static boolean putSystemLong(ContentResolver cr, String name, long value) {
        return putSystemString(cr, name, String.valueOf(value));
    }

    public static boolean putSystemFloat(ContentResolver cr, String name, float value) {
        return putSystemString(cr, name, String.valueOf(value));
    }

    public static boolean putSystemBoolean(ContentResolver cr, String name, boolean value) {
        return putSystemString(cr, name, value ? "1" : "0");
    }

    public static boolean putSecureString(ContentResolver cr, String name, String value) {
        if (cr == null || name == null || name.isEmpty()) return false;
        String safeValue = value != null ? value : "";
        try {
            boolean ok = Settings.Secure.putString(cr, name, safeValue);
            if (ok) {
                updateKaoriosTime(cr);
                putCachedString(sSecureStringCache, name, safeValue);
            }
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean putSecureInt(ContentResolver cr, String name, int value) {
        return putSecureString(cr, name, String.valueOf(value));
    }

    public static boolean putSecureLong(ContentResolver cr, String name, long value) {
        return putSecureString(cr, name, String.valueOf(value));
    }

    public static boolean putSecureFloat(ContentResolver cr, String name, float value) {
        return putSecureString(cr, name, String.valueOf(value));
    }

    public static boolean putSecureBoolean(ContentResolver cr, String name, boolean value) {
        return putSecureString(cr, name, value ? "1" : "0");
    }

    public static boolean putGlobalString(ContentResolver cr, String name, String value) {
        if (cr == null || name == null || name.isEmpty()) return false;
        String safeValue = value != null ? value : "";
        try {
            boolean ok = Settings.Global.putString(cr, name, safeValue);
            if (!ok) return false;

            if (KAORIOS_TIME.equals(name)) {
                synchronized (sSettingsCacheLock) {
                    sGlobalCacheEpoch = safeValue;
                    if (sGlobalStringCache != null) sGlobalStringCache.clear();
                    if (sSystemStringCache != null) sSystemStringCache.clear();
                    if (sSecureStringCache != null) sSecureStringCache.clear();
                    sHideCacheParsed = false;
                    if (sParsedHideCache != null) sParsedHideCache.clear();
                    if (sGlobalStringCache != null) {
                        sGlobalStringCache.put(KAORIOS_TIME, safeValue);
                    }
                }
            } else {
                if (!updateKaoriosTime(cr)) return false;
                putCachedString(sGlobalStringCache, name, safeValue);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean putGlobalInt(ContentResolver cr, String name, int value) {
        return putGlobalString(cr, name, String.valueOf(value));
    }

    public static boolean putGlobalLong(ContentResolver cr, String name, long value) {
        return putGlobalString(cr, name, String.valueOf(value));
    }

    public static boolean putGlobalFloat(ContentResolver cr, String name, float value) {
        return putGlobalString(cr, name, String.valueOf(value));
    }

    public static boolean putGlobalBoolean(ContentResolver cr, String name, boolean value) {
        return putGlobalString(cr, name, value ? "1" : "0");
    }

    public static void syncGlobalCacheAfterDirectPut(String name, String value) {
        if (name == null || name.isEmpty()) return;
        String safeValue = value != null ? value : "";

        synchronized (sSettingsCacheLock) {
            if (sGlobalStringCache != null) sGlobalStringCache.clear();
            if (sSystemStringCache != null) sSystemStringCache.clear();
            if (sSecureStringCache != null) sSecureStringCache.clear();
            sHideCacheParsed = false;
            if (sParsedHideCache != null) sParsedHideCache.clear();

            if (KAORIOS_TIME.equals(name)) {
                sGlobalCacheEpoch = safeValue;
                if (sGlobalStringCache != null) {
                    sGlobalStringCache.put(KAORIOS_TIME, safeValue);
                }
            } else {
                if (sGlobalStringCache != null) {
                    sGlobalStringCache.put(name, safeValue);
                }
            }
        }
    }

    @SuppressLint("ContextCastToPowerManager")
    public static void rebootDevice(Context context, String reason) {
        if (context == null) return;
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) pm.reboot(reason);
        } catch (Throwable e) {
        }
    }

    public static boolean forceStopApp(Context context, String packageName) {
        if (context == null || packageName == null || packageName.isEmpty()) return false;
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            Method method = am.getClass().getMethod("forceStopPackage", String.class);
            method.setAccessible(true);
            method.invoke(am, packageName);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
