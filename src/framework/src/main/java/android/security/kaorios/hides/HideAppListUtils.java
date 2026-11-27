package android.security.kaorios.hides;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Binder;
import android.os.Process;
import android.os.SystemProperties;
import android.provider.Settings;

import com.kousei.framework.KaoriosFramework;
import org.lsposed.lsparanoid.Obfuscate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Hook phía framework: mặc định, app có field {@code hideapp=true} trong
 * {@link KaoriosFramework#KAORIOS_HIDE_DEV} sẽ không thấy mọi app thứ ba.
 * Rule cũ vẫn hoạt động song song với HMA policy qua {@code KaoriosHook}.
 *
 * Đồng bộ với custom_rom_hide (AppsFilterBase) của Evolution-X.
 *
 * <p>Trước khi boot_completed vẫn trả {@code false} để không khóa luồng khởi động.
 * Mỗi lần {@link #shouldHideAppList(ContentResolver, String)} được gọi lần đầu (sau boot) sẽ set
 * sticky flag {@link KaoriosFramework#KAORIOS_HIDE_APP_WORK}=1 để app Kaorios Toolbox biết hook
 * đang chạy thật.
 */
@Obfuscate
public class HideAppListUtils {

    public static final Set<String> ROOT_PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "com.topjohnwu.magisk",
            "eu.chainfire.supersu",
            "me.weishu.kernelsu",
            "com.hzzmonet.aweyuki",
            "me.bmax.apatch",
            "org.lsposed.manager",
            "com.chelpus.lackypatch",
            "com.dimonvideo.luckypatcher",
            "com.forpda.lp",
            "ru.rusak.EasyRoot",
            "com.alephzain.framaroot",
            "com.koushikdutta.superuser",
            "com.noshufou.android.su",
            "com.yellowes.su",
            "com.kingroot.kinguser",
            "com.kingouser.com",
            "com.mgyun.shua.su",
            "com.zhiqupk.root.global",
            "com.corner23.android.universalandroot",
            "stericson.busybox",
            "stericson.busybox.donate",
            "com.jrummy.busybox.installer",
            "net.koush.supersu",
            "com.ramdroid.appquarantine",
            "com.ramdroid.appquarantinepro",
            "com.devadvance.rootcloak",
            "com.devadvance.rootcloakplus",
            "de.robv.android.xposed.installer",
            "com.saurik.substrate",
            "com.formyhm.rServer",
            "com.koushikdutta.rommanager",
            "com.koushikdutta.rommanager.license"
    )));

    public static final Set<String> ROM_PACKAGES_EXACT = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "lineageos.platform"
    )));

    public static final String[] ROM_PACKAGES = {
            "org.lineageos.",
            "com.libremobileos.",
            "com.crdroid.",
            "com.android.axion.",
            "co.aospa.",
            "io.chaldeaprjkt.",
            "org.evolution.",
            "org.lunaris.",
            "org.omnirom.",
            "org.protonaosp.",
            "com.kousei.toolbox",
            "android.security.kaorios"
    };

    public static boolean isRomPackage(String packageName) {
        if (packageName == null) return false;
        for (String romPackage : ROM_PACKAGES) {
            if (packageName.startsWith(romPackage)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isHiddenPackage(String packageName) {
        return packageName != null && (ROOT_PACKAGES.contains(packageName)
                || ROM_PACKAGES_EXACT.contains(packageName) || isRomPackage(packageName));
    }

    public static boolean isCustomRomHideEnabled(ContentResolver cr) {
        if (cr == null) return false;
        try {
            String globalVal = Settings.Global.getString(cr, KaoriosFramework.CUSTOM_ROM_HIDE);
            if (globalVal != null) {
                return KaoriosFramework.parseKaoriosBoolean(globalVal, false);
            }
        } catch (Throwable ignored) {
        }
        try {
            return Settings.Secure.getInt(cr, KaoriosFramework.CUSTOM_ROM_HIDE, 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private static volatile boolean sFlaggedOnce = false;

    private static boolean isBootCompleted() {
        try {
            return SystemProperties.getBoolean("sys.boot_completed", false);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Resolver du phong khi call-site truyen null (vd AppsFilter chay trong
     * system_server): currentApplication roi ve he thong context — dung pattern
     * getResolver() cua OmkService. Khong co thi tra null de bao toan fail-open.
     */
    private static ContentResolver resolveFallback(ContentResolver cr) {
        if (cr != null) return cr;
        try {
            android.content.Context ctx = android.app.ActivityThread.currentApplication();
            if (ctx == null) {
                android.app.ActivityThread at =
                        android.app.ActivityThread.currentActivityThread();
                if (at != null) {
                    ctx = at.getSystemContext();
                }
            }
            return ctx != null ? ctx.getContentResolver() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void markAppWorkingOnce(ContentResolver cr) {
        if (sFlaggedOnce || cr == null) return;
        synchronized (HideAppListUtils.class) {
            if (sFlaggedOnce) return;
            try {
                Settings.Global.putString(
                        cr, KaoriosFramework.KAORIOS_HIDE_APP_WORK, "1");
                sFlaggedOnce = true;
            } catch (Throwable ignored) {
                // Boot-safe: không đánh dấu để thử lại lần sau.
            }
        }
    }

    public static boolean shouldHideAppList(Context context, String packageName) {
        if (context == null) return false;
        return shouldHideAppList(context.getContentResolver(), packageName);
    }

    private static String getEffectiveManagerPackage(ContentResolver cr) {
        if (cr == null) return KaoriosFramework.DEFAULT_MANAGER_PACKAGE;
        try {
            String managerPkg = KaoriosFramework.getManagerPackage(cr);
            if (managerPkg != null && !managerPkg.isEmpty()
                    && !managerPkg.trim().isEmpty()
                    && !managerPkg.equals(KaoriosFramework.DEFAULT_MANAGER_PACKAGE)) {
                return managerPkg;
            }
        } catch (Throwable t) {
            // Fallback to default on error
        }
        return KaoriosFramework.DEFAULT_MANAGER_PACKAGE;
    }

    /**
     * Package-visible test helper: expose effective manager resolution logic.
     * @hide
     */
    static String resolveEffectiveManagerForTest(ContentResolver cr) {
        return getEffectiveManagerPackage(cr);
    }

    /**
     * Caller-view semantics (v2.0.5+): entry trong kaorios_hide_devlist co
     * hideapp=true la CALLER bi khoa nhin — moi target third-party deu bi
     * filter khoi view cua no. Exempt: chinh caller, he thong, manager,
     * provider/framework core.
     */
    public static boolean shouldHideAppList(ContentResolver cr, String packageName) {
        cr = resolveFallback(cr);
        if (cr == null || packageName == null || !isBootCompleted()) {
            return false;
        }

        int callingUid = Binder.getCallingUid();
        if (callingUid <= 0
                || (callingUid % 100000) < Process.FIRST_APPLICATION_UID) {
            return false; // system/shell/root luon nhin thay het
        }

        // Duyet TAT CA package cua uid (shared-UID: vd gms + gms.unstable)
        String[] uidPackages = packagesForUid(callingUid);
        if (uidPackages == null || uidPackages.length == 0) return false;

        String effectiveManager = getEffectiveManagerPackage(cr);
        boolean callerConfigured = false;
        for (String pkg : uidPackages) {
            if (pkg == null) continue;
            if (effectiveManager.equals(pkg) || HmaPolicy.isAweYukiManagerPackage(pkg)) return false;
            if (pkg.equals(packageName)) return false; // self / shared-self exempt
            try {
                if (KaoriosFramework.getHideConfig(cr, pkg).hideApp) {
                    callerConfigured = true;
                }
            } catch (Throwable t) {
                // bo qua package doc loi
            }
        }
        if (isCustomRomHideEnabled(cr) && isHiddenPackage(packageName)) {
            markAppWorkingOnce(cr);
            return true;
        }
        if (!callerConfigured) return false;

        if (isExemptTarget(packageName, effectiveManager)) {
            return false;
        }

        markAppWorkingOnce(cr);
        return true;
    }

    private static String[] packagesForUid(int uid) {
        try {
            return android.app.ActivityThread.getPackageManager()
                    .getPackagesForUid(uid);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isExemptTarget(String packageName, String effectiveManager) {
        return packageName.equals("android")
                || packageName.startsWith("android.")
                || packageName.startsWith("com.android.providers.")
                || packageName.equals("com.android.permissioncontroller")
                || effectiveManager.equals(packageName)
                // Hiding a WebView provider from a caller makes that caller's next
                // WebView construction fail with NameNotFoundException.
                || HmaPolicy.WEBVIEW_PROVIDER_PACKAGES.contains(packageName)
                || isCurrentWebViewPackage(packageName);
    }

    /** Provider actually serving WebView on this device (may be OEM or Trichrome). */
    private static boolean isCurrentWebViewPackage(String packageName) {
        try {
            android.content.pm.PackageInfo pi =
                    android.webkit.WebView.getCurrentWebViewPackage();
            return pi != null && packageName.equals(pi.packageName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Package-visible test helper: expose target exemption logic.
     * @hide
     */
    static boolean isExemptTargetForTest(String packageName, String effectiveManager) {
        return isExemptTarget(packageName, effectiveManager);
    }

    static void resetFlaggedOnceForTest() {
        sFlaggedOnce = false;
    }
}
