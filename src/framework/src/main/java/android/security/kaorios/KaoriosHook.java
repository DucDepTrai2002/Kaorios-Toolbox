package android.security.kaorios;

import android.content.ContentResolver;
import android.content.Context;
import android.hardware.security.keymint.KeyParameter;
import android.provider.Settings;
import android.security.kaorios.settings.AdvancedPolicyService;
import android.security.kaorios.settings.AdvancedPolicySnapshot;
import android.security.kaorios.hides.HideAppListUtils;
import android.security.kaorios.hides.HideDeveloperStatusUtils;
import android.security.kaorios.hides.HmaPolicy;
import android.security.kaorios.hides.HmaPolicyEngine;
import android.system.keystore2.IKeystoreSecurityLevel;
import android.system.keystore2.KeyDescriptor;
import android.system.keystore2.KeyEntryResponse;
import android.system.keystore2.KeyMetadata;

import com.kousei.framework.KaoriosFramework;

import java.security.KeyPair;
import java.security.cert.Certificate;
import java.util.Collection;
import org.lsposed.lsparanoid.Obfuscate;

@Obfuscate
/** @hide */
public final class KaoriosHook {
    private static volatile String sSelfPackage;

    private static String selfPackage() {
        String cached = sSelfPackage;
        if (cached != null) return cached;
        String pkg = null;
        try {
            pkg = android.app.ActivityThread.currentPackageName();
            if (pkg == null) {
                Context ctx = android.app.ActivityThread.currentApplication();
                if (ctx != null) pkg = ctx.getPackageName();
            }
        } catch (Throwable ignored) {
        }
        if (pkg != null) sSelfPackage = pkg;
        return pkg;
    }

    /**
     * Smali hook entry point for ApplicationPackageManager.hasSystemFeature.
     * Delegates to KaoriosHooks.hasSystemFeature.
     */
    public static Boolean hasSystemFeature(String name, int version) {
        try {
            return KaoriosHooks.hasSystemFeature(name, version);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Smali hook entry point for KeyStore2 / tee get key entry.
     * Legacy certificate-only backend is removed.
     */
    public static KeyEntryResponse OnGetKeyEntry(KeyDescriptor descriptor) {
        return null;
    }

    /**
     * Smali hook entry point for KeyStore2.deleteKey.
     */
    public static void Remove(int uid, String alias) {
    }

    public static KeyMetadata generateKey(IKeystoreSecurityLevel level, KeyDescriptor descriptor, Collection<KeyParameter> args) {
        return null;
    }

    private static boolean sSystemServerInitScheduled = false;

    public static synchronized void initSystemServer() {
        if (sSystemServerInitScheduled) return;
        try {
            // The caller runs before Looper.loop(); provider IPC must not block boot.
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        KaoriosHooks.initSystemServer();
                        ContentResolver cr = KaoriosFramework.obtainContentResolver();
                        // SettingsHelper primes KAORIOS_TIME (AdvancedPolicyService's
                        // generation token) on a separate thread and returns immediately.
                        // A refresh that runs before that thread lands sees a null token and
                        // defers to its retry schedule, so prime it here first.
                        try {
                            android.content.Context initCtx = SettingsHelper.getSystemContext();
                            if (initCtx != null) {
                                SettingsHelper.primeSystemSettings(initCtx.getContentResolver());
                            }
                        } catch (Throwable t) {
                            // Provider may not be reachable this early. The policy service
                            // tolerates a null token and retries on its own schedule.
                        }
                        AdvancedPolicyService.initSystemServer(cr);
                    } catch (Throwable t) {
                    }
                }
            }, "KaoriosSystemInit").start();
            sSystemServerInitScheduled = true;
        } catch (Throwable t) {
        }
    }

    public static void initContext(android.content.Context context) {
        try {
            if (context == null) {
                return;
            }

            String packageName = context.getPackageName();
            String processName = android.app.Application.getProcessName();

            // Skip system_server and SettingsProvider to avoid deadlock during early boot
            if ("android".equals(packageName) || "system".equals(processName) || "com.android.providers.settings".equals(packageName)) {
                return;
            }

            KaoriosPifInstaller.setContext(context);
            KaoriosHooks.initContext(context);
        } catch (Throwable t) {
        }
    }

    public static void initActivityThread(String packageName, String processName) {
        try {
            // Skip system_server and SettingsProvider to avoid deadlock during early boot
            if ("android".equals(packageName) || "system".equals(processName) || "com.android.providers.settings".equals(packageName)) {
                return;
            }

            PlayIntegritySpoofService.getInstance().apply(processName);

            GamePropsSpoofService gamePropsService =
                    GamePropsSpoofService.getInstance();
            if (gamePropsService.isEnabled() && packageName != null) {
                gamePropsService.spoofForPackage(packageName);
            }
        } catch (Throwable t) {
        }
    }

    /**
     * Android 17 {@code ActivityThread.handleBindApplication} bridge.
     */
    public static void initActivityThread(Object bindData) {
        try {
            if (bindData == null) {
                return;
            }
            Object process = getFieldValue(bindData, "processName");
            Object appInfo = getFieldValue(bindData, "appInfo");
            Object packageName = getFieldValue(appInfo, "packageName");
            if (!(process instanceof String) || !(packageName instanceof String)) {
                return;
            }
            initActivityThread((String) packageName, (String) process);
        } catch (Throwable t) {
        }
    }

    public static void initActivityThread(android.content.Context context, String packageName, String processName) {
        try {
            if (context != null) {
                initContext(context);
            }
            initActivityThread(packageName, processName);
        } catch (Throwable t) {
        }
    }

    public static Certificate[] CertificateChainIfNeeded(Certificate[] chain) {
        try {
            return KaoriosHooks.CertificateChainIfNeeded(chain);
        } catch (Throwable t) {
            return chain;
        }
    }

    public static Certificate[] CertificateChainIfNeeded(Object spi, String alias, Certificate[] chain) {
        try {
            return KaoriosHooks.CertificateChainIfNeeded(spi, alias, chain);
        } catch (Throwable t) {
            return chain;
        }
    }

    private static final ThreadLocal<Boolean> sPropertyHookActive =
            new ThreadLocal<Boolean>() {
                @Override
                protected Boolean initialValue() {
                    return Boolean.FALSE;
                }
            };

    public static String getSpoofedProperty(String key, String def) {
        if (Boolean.TRUE.equals(sPropertyHookActive.get())) {
            return def;
        }
        sPropertyHookActive.set(Boolean.TRUE);
        try {
            PlayIntegritySpoofService pif = PlayIntegritySpoofService.getInstance();
            if (pif.isSpoofPropsEnabled() && pif.isCurrentProcessTarget()) {
                String spoofed = pif.getSpoofedProperty(key);
                if (spoofed != null) return spoofed;
            }
            GamePropsSpoofService gp = GamePropsSpoofService.getInstance();
            if (gp.isEnabled()) {
                String spoofed = gp.getSpoofedProperty(key);
                if (spoofed != null) return spoofed;
            }
        } catch (Throwable t) {
        } finally {
            sPropertyHookActive.set(Boolean.FALSE);
        }
        return def;
    }

    private static boolean isInternalAttestationAlias(String alias) {
        return "TrickyStoreTeeCheck".equals(alias)
                || "trickystore_attestation_key".equals(alias)
                || "OmkTeeCheck".equals(alias)
                || "omk_attestation_key".equals(alias)
                || "omk_challenge_probe".equals(alias);
    }

    public static KeyPair initGenerateSoftwareKeyPair(Object spiInstance) {
        try {
            if (spiInstance == null) {
                return null;
            }
            String alias = (String) getFieldValue(spiInstance, "mEntryAlias");
            if (isInternalAttestationAlias(alias)) {
                return null;
            }
            // TrickyStoreService.needGenerate() là cổng duy nhất quyết định GENERATE.
            // null = passthrough để keystore thật xử lý.
            return KaoriosHooks.initGenerateSoftwareKeyPair(spiInstance);
        } catch (Throwable t) {
            return null;
        }
    }

    public static KeyPair initGenerateKeyPair(Object spiInstance, Object securityLevelObj, Object descriptorObj) {
        try {
            if (spiInstance == null) {
                return null;
            }
            String alias = (String) getFieldValue(spiInstance, "mEntryAlias");
            if (isInternalAttestationAlias(alias)) {
                return null;
            }
            return KaoriosHooks.initGenerateSoftwareKeyPair(spiInstance);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object getFieldValue(Object obj, String fieldName) {
        Class<?> clazz = obj != null ? obj.getClass() : null;
        while (clazz != null) {
            try {
                java.lang.reflect.Field field = clazz.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field.get(obj);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            } catch (Throwable e) {
                return null;
            }
        }
        return null;
    }

    public static boolean shouldHideDevStatus(
            ContentResolver cr, String packageName, String name) {
        return HideDeveloperStatusUtils.shouldHideDevStatus(cr, packageName, name);
    }

    public static String shouldHideDevStatusFromNameValueCache(
            ContentResolver cr, String name, int userId) {
        if (name == null || !HideDeveloperStatusUtils.isDeveloperSetting(name)) {
            return null;
        }
        if (HideDeveloperStatusUtils.isLookupInProgress()) {
            return null;
        }
        try {
            if (android.os.Process.myUid() < 10000) {
                return null;
            }
            String packageName = null;
            if (cr != null) {
                try {
                    packageName = cr.getPackageName();
                } catch (Throwable ignored) {
                }
            }
            if (packageName == null || packageName.isEmpty()) {
                packageName = selfPackage();
            }
            if (packageName == null || packageName.isEmpty()) {
                return null;
            }
            if (HideDeveloperStatusUtils.shouldHideDevStatus(cr, packageName, name)) {
                return HideDeveloperStatusUtils.getSpoofedSettingValue(name);
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Deprecated
    public static boolean shouldHideAppList(ContentResolver cr, String packageName) {
        try {
            int uid = android.os.Binder.getCallingUid();
            if (shouldHideAppListForCaller(uid, packageName, HmaPolicyEngine.userIdOf(uid))) {
                return true;
            }
        } catch (Throwable t) {
        }
        return HideAppListUtils.shouldHideAppList(cr, packageName);
    }

    @Deprecated
    public static boolean shouldHideAppList(Context context, String packageName) {
        if (context == null) {
            return shouldHideAppList((ContentResolver) null, packageName);
        }
        return shouldHideAppList(context.getContentResolver(), packageName);
    }

    public static boolean shouldHideAppListForCaller(
            int callingUid, ContentResolver cr, String packageName, int userId) {
        return shouldHideAppListForCaller(callingUid, packageName, userId);
    }

    public static boolean shouldHideAppListForCaller(
            int callingUid, Context context, String packageName, int userId) {
        return shouldHideAppListForCaller(callingUid, packageName, userId);
    }

    public static boolean shouldHideAppListForCaller(
            int callingUid, String packageName, int userId) {
        try {
            if (packageName == null) return false;
            AdvancedPolicySnapshot snapshot = AdvancedPolicyService.getSnapshot();
            int user = userId >= 0 ? userId : HmaPolicyEngine.userIdOf(callingUid);
            HmaPolicy.CompiledPolicy policy = snapshot.hmaPolicy;
            return HmaPolicyEngine.shouldHideCustomRomTarget(snapshot, callingUid, packageName)
                    || HmaPolicyEngine.shouldHideLegacyCaller(snapshot, callingUid, packageName)
                    || (snapshot.enabled && policy != null && policy.isConfigActive()
                    && HmaPolicyEngine.shouldHidePackage(policy, callingUid, packageName, user));
        } catch (Throwable t) {
            return false;
        }
    }

    public static String filterInstallerPackageName(
            ContentResolver cr, int callingUid, int userId,
            String targetPackage, String realValue) {
        try {
            if (targetPackage == null) return realValue;
            AdvancedPolicySnapshot snapshot = AdvancedPolicyService.getSnapshot();
            if (!snapshot.enabled) {
                return realValue;
            }
            HmaPolicy.CompiledPolicy policy = snapshot.hmaPolicy;
            if (policy == null || !policy.isConfigActive()) {
                return realValue;
            }
            int user = userId >= 0 ? userId : HmaPolicyEngine.userIdOf(callingUid);
            int mode = HmaPolicyEngine.getInstallationSourceMode(
                    policy, callingUid, user, targetPackage);
            if (mode == HmaPolicy.INSTALL_SOURCE_USER) {
                return HmaPolicy.PLAY_STORE_PACKAGE;
            }
            if (mode == HmaPolicy.INSTALL_SOURCE_SYSTEM) {
                return null;
            }
            return realValue;
        } catch (Throwable t) {
            return realValue;
        }
    }

    public static android.content.pm.PackageInfo spoofFakeGAppsPackageInfo(
            android.content.pm.PackageInfo pi, long flags) {
        try {
            return FakeGAppsSignatureService.spoofPackageInfo(pi, flags);
        } catch (Throwable t) {
            return pi;
        }
    }

    public static android.database.Cursor filterPhenotypeQueryResult(
            android.database.Cursor stockCursor, android.net.Uri uri, String[] projection) {
        return stockCursor;
    }

    private static volatile boolean sSecureFlaggedOnce = false;

    public static boolean isSecureFlag() {
        try {
            if (KaoriosHooks.isSecureFlag()) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        ContentResolver cr = KaoriosFramework.obtainContentResolver();
        markSecureFlagWorkingOnce(cr);
        if (cr == null) {
            return false;
        }
        int flagValue = KaoriosFramework.getGlobalInt(cr, KaoriosFramework.KAORIOS_SECURE_FLAG, 0);
        return flagValue == 1;
    }

    private static void markSecureFlagWorkingOnce(ContentResolver cr) {
        if (sSecureFlaggedOnce || cr == null) return;
        if (android.os.Process.myUid() >= 10000) {
            return;
        }
        synchronized (KaoriosHook.class) {
            if (sSecureFlaggedOnce) return;
            try {
                Settings.Global.putString(
                        cr, KaoriosFramework.KAORIOS_SECURE_FLAG_WORK, "1");
                sSecureFlaggedOnce = true;
            } catch (Throwable ignored) {
            }
        }
    }
}
