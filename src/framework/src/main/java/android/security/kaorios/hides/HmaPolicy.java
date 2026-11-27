package android.security.kaorios.hides;

import android.os.Process;

import com.kousei.framework.KaoriosFramework;
import org.lsposed.lsparanoid.Obfuscate;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Policy engine ẩn app theo caller, port từ HMA-OSS
 * (rom/aosp/.../hma/HmaPolicy.java) vào Kaorios framework.
 *
 * <p>Khác biệt so với bản gốc HMA:
 * <ul>
 *   <li>Package {@code android.security.kaorios.hides}, manager là
 *       {@code com.kousei.kaorios}.</li>
 *   <li>{@code presetContains} resolve về templates trong cùng config
 *       (self-contained, không cần manager DB riêng của HMA).</li>
 * </ul>
 *
 * <p>Snapshot bất kỳ (immutable) hoán đổi qua {@link AtomicReference}; mọi
 * failure trả kết quả gốc Android (fail-open), an toàn khi gọi từ hot-path
 * system_server.
 */
@Obfuscate
public final class HmaPolicy {
    /** Đồng bộ với configVersion mà app Kaorios Toolbox ghi ra. */
    public static final int CONFIG_VERSION = 1;

    public static final String DEFAULT_MANAGER_PACKAGE = KaoriosFramework.DEFAULT_MANAGER_PACKAGE;
    public static final String AWEYUKI_MANAGER_PACKAGE = "com.hzzmonet.aweyuki";
    public static final String PLAY_STORE_PACKAGE = "com.android.vending";

    /** UserHandle.PER_USER_RANGE — tránh hidden API getAppId/getUserId. */
    private static final int PER_USER_RANGE = 100000;

    public static final int INSTALL_SOURCE_DISABLED = 0;
    public static final int INSTALL_SOURCE_USER = 1;
    public static final int INSTALL_SOURCE_SYSTEM = 2;

    private static final Set<String> NEVER_HIDE = Set.of(
            "android", "android.media", "android.uid.system", "android.uid.shell",
            "android.uid.systemui", "com.android.permissioncontroller",
            "com.android.providers.downloads", "com.android.providers.downloads.ui",
            "com.android.providers.media", "com.android.providers.media.module",
            "com.android.providers.settings",
            "com.google.android.providers.media.module");

    /**
     * WebView provider packages. Hiding a provider from a caller makes that
     * caller's next {@code WebView} construction fail with
     * {@code NameNotFoundException}, so every hide policy must leave them
     * visible. Trichrome keeps the provider in {@code com.google.android.webview}
     * and the native library in {@code com.google.android.trichromelibrary}; the
     * library must stay visible too or the provider cannot be loaded.
     */
    public static final Set<String> WEBVIEW_PROVIDER_PACKAGES = Set.of(
            "com.google.android.webview",
            "com.android.webview",
            "com.google.android.trichromelibrary");

    /** Bridge sang PackageManager nội bộ của system_server. */
    public interface PackageState {
        String[] packagesForUid(int uid);
        boolean isSystemPackage(String packageName, int userId);
        boolean isInstalled(String packageName, int userId);
        int uidForPackage(String packageName, int userId);
        String currentWebViewPackage();
        String defaultBrowserPackage(int userId);
        boolean presetContains(String preset, String packageName);
        boolean hasGmsConnection(String packageName);
    }

    public static final class SettingReplacement {
        public final String namespace;
        public final String name;
        public final String value; // null = xoá key

        SettingReplacement(String namespace, String name, String value) {
            this.namespace = namespace;
            this.name = name;
            this.value = value;
        }
    }

    private static final class AppRule {
        final boolean whitelist;
        final boolean exposeSystemInWhitelist;
        final boolean hideInstallSource;
        final boolean hideSystemInstallSource;
        final boolean excludeOwnInstallSource;
        final Set<String> normal;
        final Set<String> opposite;
        final Set<String> templates;
        final Set<String> presets;
        final Set<String> settingTemplates;
        final Set<String> settingPresets;

        AppRule(org.json.JSONObject value) {
            if (value == null) value = new org.json.JSONObject();
            whitelist = value.optBoolean("useWhitelist", false);
            exposeSystemInWhitelist = value.optBoolean("excludeSystemApps", true);
            hideInstallSource = value.optBoolean("hideInstallationSource", false);
            hideSystemInstallSource =
                    value.optBoolean("hideSystemInstallationSource", false);
            excludeOwnInstallSource =
                    value.optBoolean("excludeTargetInstallationSource", false);
            normal = stringSet(value.optJSONArray("extraAppList"));
            opposite = stringSet(value.optJSONArray("extraOppositeAppList"));
            templates = stringSet(value.optJSONArray("applyTemplates"));
            presets = stringSet(value.optJSONArray("applyPresets"));
            settingTemplates = stringSet(value.optJSONArray("applySettingTemplates"));
            settingPresets = stringSet(value.optJSONArray("applySettingsPresets"));
        }
    }

    public static final class CompiledPolicy {
        public static final CompiledPolicy EMPTY = new CompiledPolicy();
        final Map<String, AppRule> rules;
        final Map<String, Set<String>> templates;
        final Map<String, Map<String, SettingReplacement>> settingTemplates;
        final Set<String> ignoredPresetPackages;
        final Set<String> installSourceSpoof;
        final boolean webViewProtection;
        final String rawJson;
        public final String managerPackage;

        private CompiledPolicy() {
            rules = Map.of();
            templates = Map.of();
            settingTemplates = Map.of();
            ignoredPresetPackages = Set.of();
            installSourceSpoof = Set.of();
            webViewProtection = true;
            rawJson = "{}";
            managerPackage = DEFAULT_MANAGER_PACKAGE;
        }

        CompiledPolicy(org.json.JSONObject root, String raw, String managerPkg) {
            rules = parseRules(root != null ? root.optJSONObject("scope") : null);
            templates = parseTemplates(root != null ? root.optJSONObject("templates") : null);
            settingTemplates =
                    parseSettingTemplates(root != null ? root.optJSONObject("settingsTemplates") : null);
            ignoredPresetPackages =
                    stringSet(root != null ? root.optJSONArray("ignoredPackagesForPresets") : null);
            installSourceSpoof =
                    stringSet(root != null ? root.optJSONArray("installSourceSpoof") : null);
            webViewProtection = root != null ? root.optBoolean("webViewProtection", true) : true;
            rawJson = raw != null ? raw : "{}";
            managerPackage = (managerPkg != null && !managerPkg.isEmpty()) ? managerPkg : DEFAULT_MANAGER_PACKAGE;
        }

        public boolean isConfigActive() {
            return this != EMPTY;
        }
    }

    private final PackageState mPackages;
    private final AtomicReference<CompiledPolicy> mSnapshot =
            new AtomicReference<>(CompiledPolicy.EMPTY);

    public HmaPolicy(PackageState packages) {
        mPackages = packages;
    }

    public static CompiledPolicy compilePolicy(String json) throws Exception {
        return compilePolicy(json, DEFAULT_MANAGER_PACKAGE);
    }

    public static CompiledPolicy compilePolicy(String json, String managerPackage) throws Exception {
        if (json == null || json.trim().isEmpty()) {
            return new CompiledPolicy(null, "{}", managerPackage);
        }
        org.json.JSONObject root = new org.json.JSONObject(json);
        if (root.optInt("configVersion", -1) != CONFIG_VERSION) {
            throw new IllegalArgumentException(
                    "Unsupported kaorios_hma_config version: "
                            + root.optInt("configVersion", -1));
        }
        return new CompiledPolicy(root, json, managerPackage);
    }

    /** Compile JSON thành snapshot mới mà chưa kích hoạt. Ném Exception nếu sai. */
    public Object compile(String json) throws Exception {
        return compilePolicy(json);
    }

    public void activate(Object compiled) {
        if (!(compiled instanceof CompiledPolicy)) {
            throw new IllegalArgumentException("Not a Kaorios HMA policy snapshot");
        }
        mSnapshot.set((CompiledPolicy) compiled);
    }

    public void clear() {
        mSnapshot.set(CompiledPolicy.EMPTY);
    }

    public boolean isConfigActive() {
        return mSnapshot.get().isConfigActive();
    }

    /** Dùng bởi presetContains của engine: preset == template cùng tên. */
    boolean templateContains(String templateName, String packageName) {
        Set<String> members = mSnapshot.get().templates.get(templateName);
        return members != null && packageName != null && members.contains(packageName);
    }

    public boolean shouldHidePackage(int callingUid,
                                     String targetPackage, int userId) {
        return shouldHidePackage(mSnapshot.get(), mPackages, callingUid, targetPackage, userId);
    }

    public static boolean shouldHidePackage(CompiledPolicy snapshot,
                                            PackageState packages,
                                            int callingUid,
                                            String targetPackage, int userId) {
        if (snapshot == null || !snapshot.isConfigActive() || packages == null) {
            return false;
        }
        callingUid = normalizeCallerUid(callingUid);
        if (callingUid <= 0
                || (callingUid % PER_USER_RANGE) < Process.FIRST_APPLICATION_UID
                || targetPackage == null
                || isNeverHideTarget(targetPackage, snapshot.managerPackage)) {
            return false;
        }
        try {
            if (packages.uidForPackage(targetPackage, userId) == callingUid) {
                return false;
            }
        } catch (Throwable ignored) {
            // Không tra được UID đích → fail-open.
        }
        try {
            String[] callers = packages.packagesForUid(callingUid);
            if (callers == null || callers.length == 0) return false;
            if (containsManager(callers, snapshot.managerPackage)) {
                return false;
            }
            for (String caller : callers) {
                if (shouldHide(snapshot, packages, caller, targetPackage, userId)) {
                    return true;
                }
            }
        } catch (Throwable t) {
        }
        return false;
    }

    public static boolean shouldHideLegacyCaller(CompiledPolicy snapshot, Set<String> hideCallers,
                                                 PackageState packages, int callingUid,
                                                 String targetPackage) {
        if (snapshot == null || hideCallers == null || hideCallers.isEmpty()
                || packages == null || callingUid <= 0
                || (callingUid % PER_USER_RANGE) < Process.FIRST_APPLICATION_UID
                || targetPackage == null || isNeverHideTarget(targetPackage, snapshot.managerPackage)
                || targetPackage.startsWith("android.")
                || targetPackage.startsWith("com.android.providers.")) {
            return false;
        }
        // The legacy hideapp toggle has no webViewProtection control, so WebView
        // providers are always exempt here: hiding a provider crashes every app
        // that constructs a WebView.
        if (isWebViewProvider(snapshot, packages, targetPackage)) {
            return false;
        }
        try {
            String[] callers = packages.packagesForUid(callingUid);
            if (callers == null || containsManager(callers, snapshot.managerPackage)) return false;
            boolean configured = false;
            for (String caller : callers) {
                if (targetPackage.equals(caller)) return false;
                if (hideCallers.contains(caller)) configured = true;
            }
            return configured;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Determine the single effective manager package.
     * When a valid dynamic manager is configured, it becomes the manager.
     * Otherwise, the default manager is used.
     * Only ONE package receives manager exemptions at any time.
     */
    private static String effectiveManagerPackage(String managerPackage) {
        if (managerPackage != null && !managerPackage.isEmpty() 
                && !managerPackage.equals(DEFAULT_MANAGER_PACKAGE)) {
            return managerPackage;
        }
        return DEFAULT_MANAGER_PACKAGE;
    }

    private static boolean isManager(String packageName, String managerPackage) {
        if (packageName == null) return false;
        String effective = effectiveManagerPackage(managerPackage);
        return effective.equals(packageName);
    }

    private static boolean isNeverHideTarget(String targetPackage, String managerPackage) {
        return NEVER_HIDE.contains(targetPackage) || isManager(targetPackage, managerPackage);
    }

    /**
     * WebView providers that must stay visible: hiding one makes the caller's
     * next {@code WebView} construction fail. Used by both the HMA rule path and
     * the legacy {@code hideapp} caller path.
     */
    private static boolean isWebViewProvider(CompiledPolicy snapshot, PackageState packages,
                                             String packageName) {
        if (packageName == null) return false;
        if (WEBVIEW_PROVIDER_PACKAGES.contains(packageName)) return true;
        if (packages == null || snapshot == null) return false;
        String webView = safe(packages.currentWebViewPackage());
        return !webView.isEmpty() && webView.equals(packageName);
    }

    private static boolean isDefaultBrowser(PackageState packages, String packageName, int userId) {
        if (packages == null || packageName == null) return false;
        String browser = safe(packages.defaultBrowserPackage(userId));
        return !browser.isEmpty() && browser.equals(packageName);
    }

    public static boolean isAweYukiManagerPackage(String packageName) {
        return AWEYUKI_MANAGER_PACKAGE.equals(packageName);
    }

    private static boolean isNeverHideCaller(String caller, String managerPackage) {
        if (caller == null) return false;
        if (NEVER_HIDE.contains(caller)) return true;
        return isManager(caller, managerPackage) || isAweYukiManagerPackage(caller);
    }

    private static boolean shouldHide(CompiledPolicy snapshot, PackageState packages,
                                      String caller, String target, int userId) {
        if (caller == null || caller.equals(target)
                || isNeverHideCaller(caller, snapshot.managerPackage)) {
            return false;
        }

        if (isManager(target, snapshot.managerPackage)) {
            return false;
        }

        AppRule rule = snapshot.rules.get(caller);
        if (rule == null) return false;

        if (snapshot.webViewProtection) {
            if (isWebViewProvider(snapshot, packages, target)
                    || isWebViewProvider(snapshot, packages, caller)
                    || isDefaultBrowser(packages, target, userId)
                    || isDefaultBrowser(packages, caller, userId)) {
                return false;
            }
        }
        if (rule.normal.contains(target)) return !rule.whitelist;
        if (rule.opposite.contains(target)) return rule.whitelist;
        for (String template : rule.templates) {
            Set<String> members = snapshot.templates.get(template);
            if (members != null && members.contains(target)) {
                if (isGmsExempt(packages, caller, target)) return false;
                return !rule.whitelist;
            }
        }
        if (!snapshot.ignoredPresetPackages.contains(target)) {
            for (String preset : rule.presets) {
                Set<String> members = snapshot.templates.get(preset);
                boolean contains = members != null ? members.contains(target)
                        : packages.presetContains(preset, target);
                if (!contains) continue;
                String effectiveCaller =
                        PLAY_STORE_PACKAGE.equals(caller)
                                ? "com.google.android.gms" : caller;
                return !isGmsExempt(packages, effectiveCaller, target);
            }
        }
        if (rule.whitelist && rule.exposeSystemInWhitelist
                && packages.isSystemPackage(target, userId)) {
            return false;
        }
        return rule.whitelist;
    }

    private static String safe(String v) {
        return v != null ? v : "";
    }

    /** Caller là app manager (Kaorios Toolbox hoặc AweYukiSU Manager) → luôn exempt như bản gốc HMA. */
    private static boolean containsManager(String[] packages, String managerPackage) {
        if (packages == null) return false;
        for (String packageName : packages) {
            if (isManager(packageName, managerPackage)
                    || isAweYukiManagerPackage(packageName)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isGmsExempt(PackageState packages, String caller, String target) {
        return ("com.google.android.gms".equals(caller)
                || "com.google.android.gsf".equals(caller))
                && packages != null && packages.hasGmsConnection(target);
    }

    /** Thay thế giá trị Settings per-caller cho hook SettingsProvider GET. */
    public SettingReplacement getSettingReplacement(int callingUid, int userId,
                                                    String namespace,
                                                    String name) {
        return getSettingReplacement(mSnapshot.get(), mPackages, callingUid, userId, namespace, name);
    }

    public static SettingReplacement getSettingReplacement(CompiledPolicy snapshot,
                                                           PackageState packages,
                                                           int callingUid, int userId,
                                                           String namespace,
                                                           String name) {
        if (snapshot == null || !snapshot.isConfigActive() || packages == null) {
            return null;
        }
        callingUid = normalizeCallerUid(callingUid);
        if (callingUid <= 0 || namespace == null || name == null
                || (callingUid % PER_USER_RANGE) < Process.FIRST_APPLICATION_UID) {
            return null;
        }
        try {
            String[] callers = packages.packagesForUid(callingUid);
            if (callers == null || containsManager(callers, snapshot.managerPackage)) return null;
            for (String caller : callers) {
                AppRule rule = snapshot.rules.get(caller);
                if (rule == null) continue;
                for (String template : rule.settingTemplates) {
                    Map<String, SettingReplacement> replacements =
                            snapshot.settingTemplates.get(template);
                    if (replacements == null) continue;
                    SettingReplacement found =
                            replacements.get(namespace + '\u0000' + name);
                    if (found != null) {
                        return found;
                    }
                }
                SettingReplacement preset =
                        builtInSettingPreset(rule, namespace, name);
                if (preset != null) {
                    return preset;
                }
            }
        } catch (Throwable t) {
        }
        return null;
    }

    private static SettingReplacement builtInSettingPreset(AppRule rule,
                                                           String ns,
                                                           String name) {
        if (rule.settingPresets.contains("dev_options")) {
            if ("global".equals(ns)
                    && ("adb_enabled".equals(name)
                        || "adb_wifi_enabled".equals(name)
                        || "development_settings_enabled".equals(name))) {
                return new SettingReplacement(ns, name, "0");
            }
            if ("global".equals(ns) && "hidden_api_policy".equals(name)) {
                return new SettingReplacement(ns, name, null);
            }
            if ("secure".equals(ns) && "mock_location".equals(name)) {
                return new SettingReplacement(ns, name, "0");
            }
        }
        if (rule.settingPresets.contains("accessibility") && "secure".equals(ns)) {
            if ("accessibility_enabled".equals(name)) {
                return new SettingReplacement(ns, name, "0");
            }
            if ("enabled_accessibility_services".equals(name)) {
                return new SettingReplacement(ns, name, "");
            }
        }
        if (rule.settingPresets.contains("input_method") && "secure".equals(ns)) {
            if ("default_input_method".equals(name)) {
                return new SettingReplacement(ns, name,
                        "com.google.android.inputmethod.latin/"
                                + "com.android.inputmethod.latin.LatinIME");
            }
            if ("tts_default_synth".equals(name)) {
                return new SettingReplacement(ns, name, "com.google.android.tts");
            }
        }
        return null;
    }

    /**
     * Chế độ spoof install-source cho caller hiện tại:
     * {@code 0}=giữ nguyên, {@code 1}=gắn Play Store, {@code 2}=xoá sạch.
     */
    public int installationSourceMode(int callingUid, int userId,
                                      String targetPackage) {
        return installationSourceMode(mSnapshot.get(), mPackages, callingUid, userId, targetPackage);
    }

    public static int installationSourceMode(CompiledPolicy snapshot,
                                             PackageState packages,
                                             int callingUid, int userId,
                                             String targetPackage) {
        if (snapshot == null || !snapshot.isConfigActive() || packages == null) {
            return INSTALL_SOURCE_DISABLED;
        }
        callingUid = normalizeCallerUid(callingUid);
        if (callingUid <= 0 || targetPackage == null
                || (callingUid % PER_USER_RANGE) < Process.FIRST_APPLICATION_UID
                || !packages.isInstalled(targetPackage, userId)) {
            return INSTALL_SOURCE_DISABLED;
        }
        try {
            String[] callers = packages.packagesForUid(callingUid);
            if (callers == null || containsManager(callers, snapshot.managerPackage)) {
                return INSTALL_SOURCE_DISABLED;
            }
            // Target-centric spoof: any app caller that queries a selected target
            // receives the Play Store as installer, without a per-caller rule.
            if (snapshot.installSourceSpoof.contains(targetPackage)) {
                return INSTALL_SOURCE_USER;
            }
            for (String caller : callers) {
                AppRule rule = snapshot.rules.get(caller);
                if (rule == null || !rule.hideInstallSource) continue;
                if (caller.equals(targetPackage)
                        && rule.excludeOwnInstallSource) {
                    continue;
                }
                if (packages.isSystemPackage(targetPackage, userId)) {
                    if (rule.hideSystemInstallSource) {
                        return INSTALL_SOURCE_SYSTEM;
                    }
                } else {
                    return INSTALL_SOURCE_USER;
                }
            }
        } catch (Throwable t) {
        }
        return INSTALL_SOURCE_DISABLED;
    }

    private static Map<String, AppRule> parseRules(org.json.JSONObject object) {
        if (object == null) return Map.of();
        Map<String, AppRule> result = new java.util.HashMap<>();
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, new AppRule(object.optJSONObject(key)));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Set<String>> parseTemplates(
            org.json.JSONObject object) {
        if (object == null) return Map.of();
        Map<String, Set<String>> result = new java.util.HashMap<>();
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            org.json.JSONObject template = object.optJSONObject(key);
            result.put(key, stringSet(template == null
                    ? null : template.optJSONArray("appList")));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Map<String, SettingReplacement>>
    parseSettingTemplates(org.json.JSONObject object) {
        if (object == null) return Map.of();
        Map<String, Map<String, SettingReplacement>> result =
                new java.util.HashMap<>();
        java.util.Iterator<String> it = object.keys();
        while (it.hasNext()) {
            String key = it.next();
            Map<String, SettingReplacement> replacements =
                    new java.util.HashMap<>();
            org.json.JSONObject template = object.optJSONObject(key);
            org.json.JSONArray list = template == null
                    ? null : template.optJSONArray("settingsList");
            if (list != null) {
                for (int i = 0; i < list.length(); i++) {
                    org.json.JSONObject item = list.optJSONObject(i);
                    if (item == null) continue;
                    String name = item.optString("name", null);
                    String namespace = item.optString("database", "global");
                    if (name == null || !isNamespace(namespace)) continue;
                    String value = item.isNull("value")
                            ? null : item.optString("value", null);
                    replacements.put(namespace + '\u0000' + name,
                            new SettingReplacement(namespace, name, value));
                }
            }
            result.put(key, Collections.unmodifiableMap(replacements));
        }
        return Collections.unmodifiableMap(result);
    }

    private static boolean isNamespace(String value) {
        return "secure".equals(value) || "system".equals(value)
                || "global".equals(value);
    }

    private static Set<String> stringSet(org.json.JSONArray array) {
        if (array == null || array.length() == 0) return Set.of();
        Set<String> result = new java.util.HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, null);
            if (value != null) result.add(value);
        }
        return Collections.unmodifiableSet(result);
    }

    private static int normalizeCallerUid(int uid) {
        if (uid > 0 && Process.isSdkSandboxUid(uid)) {
            try {
                return Process.getAppUidForSdkSandboxUid(uid);
            } catch (Throwable ignored) {
                return uid;
            }
        }
        return uid;
    }
}
