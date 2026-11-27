package android.security.kaorios.hides;

import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.IPackageManager;
import android.net.Uri;
import android.os.Binder;
import android.os.Process;
import android.security.kaorios.settings.AdvancedPolicyService;
import android.security.kaorios.settings.AdvancedPolicySnapshot;

import com.kousei.framework.KaoriosFramework;

import org.lsposed.lsparanoid.Obfuscate;

import java.lang.reflect.Method;

/**
 * Engine chạy chính sách {@link HmaPolicy} bên trong system_server.
 *
 * <p>Các entry point ẩn app và installer chỉ dùng snapshot đã publish bởi
 * {@link AdvancedPolicyService}; không đọc Settings trên luồng PackageManager.
 * Tra cứu package dùng danh tính system_server và guard tái nhập theo thread.
 * Lỗi trả kết quả gốc Android; danh tính Binder luôn được khôi phục.
 */
@Obfuscate
public final class HmaPolicyEngine {

    private static final String DEFAULT_BROWSER_PROBE_URL = "http://www.example.com/";
    /** UserHandle.PER_USER_RANGE — tránh hidden API getUserId. */
    private static final int PER_USER_RANGE = 100000;

    private static final ThreadLocal<Boolean> sInPackageQuery = new ThreadLocal<>();

    private static final HmaPolicyEngine sInstance = new HmaPolicyEngine();

    private final PackageStateBridge mBridge = new PackageStateBridge();
    private final HmaPolicy mPolicy = new HmaPolicy(mBridge);
    private HmaPolicyEngine() {}

    public static HmaPolicyEngine getInstance() {
        return sInstance;
    }

    public static boolean shouldHidePackage(HmaPolicy.CompiledPolicy policy,
                                            int callingUid,
                                            String targetPackage,
                                            int userId) {
        if (policy == null || !policy.isConfigActive() || targetPackage == null) {
            return false;
        }
        // PackageManager can re-enter package visibility hooks during these lookups.
        if (Boolean.TRUE.equals(sInPackageQuery.get())) return false;
        long identity = Binder.clearCallingIdentity();
        sInPackageQuery.set(Boolean.TRUE);
        try {
            return HmaPolicy.shouldHidePackage(policy, sInstance.mBridge, callingUid, targetPackage, userId);
        } finally {
            sInPackageQuery.remove();
            Binder.restoreCallingIdentity(identity);
        }
    }

    public static boolean shouldHideLegacyCaller(AdvancedPolicySnapshot snapshot,
                                                  int callingUid, String targetPackage) {
        if (snapshot == null || snapshot.legacyHideCallers.isEmpty()) return false;
        if (Boolean.TRUE.equals(sInPackageQuery.get())) return false;
        long identity = Binder.clearCallingIdentity();
        sInPackageQuery.set(Boolean.TRUE);
        try {
            return HmaPolicy.shouldHideLegacyCaller(snapshot.hmaPolicy, snapshot.legacyHideCallers,
                    sInstance.mBridge, callingUid, targetPackage);
        } finally {
            sInPackageQuery.remove();
            Binder.restoreCallingIdentity(identity);
        }
    }

    public static boolean shouldHideCustomRomTarget(AdvancedPolicySnapshot snapshot,
                                                    int callingUid,
                                                    String targetPackage) {
        if (snapshot == null || !snapshot.customRomHide || targetPackage == null) {
            return false;
        }
        if (callingUid <= 0 || (callingUid % PER_USER_RANGE) < Process.FIRST_APPLICATION_UID) {
            return false;
        }
        if (!HideAppListUtils.isHiddenPackage(targetPackage)) {
            return false;
        }
        if (Boolean.TRUE.equals(sInPackageQuery.get())) return false;
        long identity = Binder.clearCallingIdentity();
        sInPackageQuery.set(Boolean.TRUE);
        try {
            String[] callers = sInstance.mBridge.packagesForUid(callingUid);
            if (callers == null || callers.length == 0) return false;
            String effectiveManager = snapshot.managerPackage;
            for (String caller : callers) {
                if (caller == null) continue;
                if (caller.equals(targetPackage)) return false;
                if (effectiveManager.equals(caller)
                        || HmaPolicy.isAweYukiManagerPackage(caller)) {
                    return false;
                }
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            sInPackageQuery.remove();
            Binder.restoreCallingIdentity(identity);
        }
    }

    public static HmaPolicy.SettingReplacement getSettingReplacement(
            HmaPolicy.CompiledPolicy policy,
            int callingUid, int userId,
            String namespace, String name) {
        if (policy == null || !policy.isConfigActive()) {
            return null;
        }
        // PackageManager can re-enter package visibility hooks during these lookups.
        if (Boolean.TRUE.equals(sInPackageQuery.get())) return null;
        long identity = Binder.clearCallingIdentity();
        sInPackageQuery.set(Boolean.TRUE);
        try {
            return HmaPolicy.getSettingReplacement(policy, sInstance.mBridge, callingUid, userId, namespace, name);
        } finally {
            sInPackageQuery.remove();
            Binder.restoreCallingIdentity(identity);
        }
    }

    public static int getInstallationSourceMode(
            HmaPolicy.CompiledPolicy policy,
            int callingUid, int userId,
            String targetPackage) {
        if (policy == null || !policy.isConfigActive()) {
            return HmaPolicy.INSTALL_SOURCE_DISABLED;
        }
        // PackageManager can re-enter package visibility hooks during these lookups.
        if (Boolean.TRUE.equals(sInPackageQuery.get())) return HmaPolicy.INSTALL_SOURCE_DISABLED;
        long identity = Binder.clearCallingIdentity();
        sInPackageQuery.set(Boolean.TRUE);
        try {
            return HmaPolicy.installationSourceMode(policy, sInstance.mBridge, callingUid, userId, targetPackage);
        } finally {
            sInPackageQuery.remove();
            Binder.restoreCallingIdentity(identity);
        }
    }

    public static ContentResolver resolveResolver(ContentResolver cr) {
        if (cr != null) return cr;
        return getResolverFallback();
    }

    /**
     * Entry gọn cho hook: quyết định ẩn theo caller hiện tại của binder.
     * Trả false (hiển thị bình thường) khi mọi điều kiện không đạt.
     */
    /**
     * @deprecated Legacy synchronous ContentResolver path. In Android 17, use
     * {@link #shouldHidePackage(HmaPolicy.CompiledPolicy, int, String, int)} via
     * {@link android.security.kaorios.settings.AdvancedPolicyService#getSnapshot()}.
     */
    @Deprecated
    public static boolean shouldHidePackage(ContentResolver cr,
                                            String targetPackage) {
        int uid = Binder.getCallingUid();
        return shouldHidePackageForCaller(cr, uid, targetPackage, userIdOf(uid));
    }

    /**
     * @deprecated Legacy synchronous ContentResolver path. In Android 17, use
     * {@link #shouldHidePackage(HmaPolicy.CompiledPolicy, int, String, int)} via
     * {@link android.security.kaorios.settings.AdvancedPolicyService#getSnapshot()}.
     */
    @Deprecated
    public static boolean shouldHidePackageForCaller(ContentResolver cr,
                                                     int callingUid,
                                                     String targetPackage,
                                                     int userId) {
        AdvancedPolicySnapshot snapshot = AdvancedPolicyService.getSnapshot();
        return shouldHideCustomRomTarget(snapshot, callingUid, targetPackage)
                || (snapshot.enabled && shouldHidePackage(snapshot.hmaPolicy, callingUid, targetPackage, userId));
    }

    /**
     * Spoof install-source: trả tên installer thay thế
     * ({@code com.android.vending}), {@code null} = xoá sạch, hoặc
     * {@code realValue} khi không can thiệp.
     */
    public static String filterInstallerPackageName(ContentResolver cr,
                                                    int callingUid, int userId,
                                                    String targetPackage,
                                                    String realValue) {
        if (targetPackage == null) return realValue;
        int mode = getInstallationSourceMode(cr, callingUid, userId, targetPackage);
        if (mode == HmaPolicy.INSTALL_SOURCE_USER) {
            return HmaPolicy.PLAY_STORE_PACKAGE;
        }
        if (mode == HmaPolicy.INSTALL_SOURCE_SYSTEM) {
            return null;
        }
        return realValue;
    }

    public static int getInstallationSourceMode(ContentResolver cr,
                                                int callingUid, int userId,
                                                String targetPackage) {
        AdvancedPolicySnapshot snapshot = AdvancedPolicyService.getSnapshot();
        return snapshot.enabled
                ? getInstallationSourceMode(snapshot.hmaPolicy, callingUid, userId, targetPackage)
                : HmaPolicy.INSTALL_SOURCE_DISABLED;
    }

    /**
     * @deprecated Legacy SettingsProvider hook path. In Android 17 cross-process architecture,
     * use {@link android.security.kaorios.settings.AdvancedPolicyService#filterSettingsCall(String, String)}.
     */
    @Deprecated
    public static String filterSettingValue(ContentResolver cr,
                                            String namespace, String name,
                                            String original) {
        android.os.Bundle decision = AdvancedPolicyService.filterSettingsCall("GET_" + namespace, name);
        return decision != null ? decision.getString("value") : original;
    }

    /**
     * @deprecated Legacy SettingsProvider hook path. In Android 17 cross-process architecture,
     * use {@link android.security.kaorios.settings.AdvancedPolicyService#filterSettingsCall(String, String)}.
     */
    @Deprecated
    public static boolean shouldRemoveSetting(ContentResolver cr,
                                              String namespace, String name) {
        android.os.Bundle decision = AdvancedPolicyService.filterSettingsCall("GET_" + namespace, name);
        return decision != null && decision.getString("value") == null;
    }

    /** userId từ uid (UserHandle.getUserId là hidden API nên tự chia PER_USER_RANGE). */
    public static int userIdOf(int uid) {
        return uid / PER_USER_RANGE;
    }

    /**
     * Resolver du phong khi call-site truyen null — dung pattern getResolver()
     * cua OmkService: currentApplication roi ve he thong context cua system_server.
     */
    private static ContentResolver getResolverFallback() {
        try {
            android.content.Context context = android.app.ActivityThread.currentApplication();
            if (context == null) {
                android.app.ActivityThread at =
                        android.app.ActivityThread.currentActivityThread();
                if (at != null) {
                    context = at.getSystemContext();
                }
            }
            return context != null ? context.getContentResolver() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public synchronized Object compileAndActivate(String raw) throws Exception {
        if (raw == null || raw.trim().isEmpty()) {
            mPolicy.clear();
            return null;
        }
        Object compiled = mPolicy.compile(raw);
        mPolicy.activate(compiled);
        return compiled;
    }

    public synchronized void clearPolicy() {
        mPolicy.clear();
    }

    public HmaPolicy.SettingReplacement getSettingReplacement(
            int callingUid, String namespace, String name) {
        return mPolicy.getSettingReplacement(callingUid, userIdOf(callingUid), namespace, name);
    }

    /** Bridge PackageState qua IPackageManager của system_server. */
    static final class PackageStateBridge
            implements HmaPolicy.PackageState {

        @Override
        public String[] packagesForUid(int uid) {
            try {
                IPackageManager pm = android.app.ActivityThread.getPackageManager();
                return pm != null ? pm.getPackagesForUid(uid) : null;
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public boolean isSystemPackage(String packageName, int userId) {
            android.content.pm.ApplicationInfo info =
                    getApplicationInfo(packageName, userId);
            return info != null
                    && (info.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
        }

        @Override
        public boolean isInstalled(String packageName, int userId) {
            return getApplicationInfo(packageName, userId) != null;
        }

        @Override
        public int uidForPackage(String packageName, int userId) {
            try {
                IPackageManager pm = android.app.ActivityThread.getPackageManager();
                if (pm == null) return -1;
                try {
                    return pm.getPackageUid(packageName, 0L, userId);
                } catch (Throwable t) {
                    return pm.getPackageUid(packageName, 0, userId);
                }
            } catch (Throwable t) {
                return -1;
            }
        }

        @Override
        public String currentWebViewPackage() {
            try {
                android.content.pm.PackageInfo pi =
                        android.webkit.WebView.getCurrentWebViewPackage();
                return pi != null ? pi.packageName : null;
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public String defaultBrowserPackage(int userId) {
            try {
                IPackageManager pm = android.app.ActivityThread.getPackageManager();
                if (pm == null) return null;
                Intent intent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse(DEFAULT_BROWSER_PROBE_URL));
                intent.addCategory(Intent.CATEGORY_BROWSABLE);
                Method method = findResolveIntentMethod(IPackageManager.class);
                if (method == null) return null;
                Class<?>[] types = method.getParameterTypes();
                Object result;
                if (types.length >= 4 && types[2] == long.class) {
                    result = method.invoke(pm, intent, null,
                            (long) android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
                            userId);
                } else {
                    result = method.invoke(pm, intent, null,
                            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
                            userId);
                }
                if (result instanceof android.content.pm.ResolveInfo) {
                    android.content.pm.ResolveInfo ri =
                            (android.content.pm.ResolveInfo) result;
                    return ri.activityInfo != null
                            ? ri.activityInfo.packageName : null;
                }
                if (result != null) {
                    // ParceledListSlice<ResolveInfo> trên API mới.
                    Method getList = result.getClass()
                            .getMethod("getList");
                    java.util.List<?> list = (java.util.List<?>) getList.invoke(result);
                    if (list != null && !list.isEmpty()
                            && list.get(0)
                            instanceof android.content.pm.ResolveInfo) {
                        android.content.pm.ResolveInfo ri =
                                (android.content.pm.ResolveInfo) list.get(0);
                        return ri.activityInfo != null
                                ? ri.activityInfo.packageName : null;
                    }
                }
            } catch (Throwable t) {
            }
            return null;
        }

        @Override
        public boolean presetContains(String preset, String packageName) {
            // Self-contained: preset resolve về template cùng tên trong config.
            try {
                return sInstance.mPolicy.templateContains(preset, packageName);
            } catch (Throwable t) {
                return false;
            }
        }

        /**
         * Checks whether the target package has a connection to GMS.
         *
         * Upstream HMA-OSS checks package manifest metadata and uses-library entries
         * (e.g. com.google.android.gms.version). Because this method is invoked on the
         * synchronous package filtering hot path (e.g., ComputerEngine hook), executing
         * deep package manifest IPC queries would introduce latency and recursion risks.
         *
         * Therefore, this implementation intentionally behaves fail-open (returns true
         * for valid package names, and false for null) to guarantee that GMS queries
         * never break Google Play services, push notifications, attestation, or location.
         */
        @Override
        public boolean hasGmsConnection(String packageName) {
            if (packageName == null) return false;
            return true;
        }

        private static android.content.pm.ApplicationInfo getApplicationInfo(
                String packageName, int userId) {
            try {
                IPackageManager pm = android.app.ActivityThread.getPackageManager();
                if (pm == null) return null;
                try {
                    return pm.getApplicationInfo(packageName, 0L, userId);
                } catch (Throwable t) {
                    return pm.getApplicationInfo(packageName, 0, userId);
                }
            } catch (Throwable t) {
                return null;
            }
        }

        private static Method findResolveIntentMethod(Class<?> iface) {
            for (Method m : iface.getMethods()) {
                if (!"resolveIntent".equals(m.getName())) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 4 && p[0] == Intent.class
                        && p[1] == String.class
                        && (p[2] == long.class || p[2] == int.class)
                        && p[3] == int.class) {
                    return m;
                }
            }
            return null;
        }
    }
}
