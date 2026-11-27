package android.security.kaorios.settings;

import android.app.ActivityThread;
import android.content.ContentResolver;
import android.content.pm.IPackageManager;
import android.os.Binder;
import android.os.Process;
import android.security.kaorios.hides.HideAppListUtils;
import android.security.kaorios.hides.HmaPolicy;
import android.security.kaorios.hides.HmaPolicyEngine;
import com.kousei.framework.KaoriosFramework;
import org.lsposed.lsparanoid.Obfuscate;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@Obfuscate
public final class AdvancedPolicyService extends IAdvancedPolicyService.Stub {
    public enum InitState {
        UNINITIALIZED,
        REGISTRATION_FAILED,
        SERVICE_REGISTERED,
        OBSERVER_REGISTERED,
        READY
    }

    public enum RefreshResult {
        SUCCESS,
        TORN_GENERATION,
        INVALID_CONFIG,
        READ_FAILURE
    }

    public static final int MAX_REGISTRATION_RETRIES = 5;
    private static final long REGISTRATION_RETRY_DELAY_MS = 1000L;
    public static final int MAX_INITIAL_REFRESH_RETRIES = 5;
    private static final long INITIAL_REFRESH_RETRY_DELAY_MS = 1000L;

    private static String effectiveManagerPackage(String managerPackage) {
        if (managerPackage != null && !managerPackage.isEmpty()
                && !managerPackage.equals(KaoriosFramework.DEFAULT_MANAGER_PACKAGE)) {
            return managerPackage;
        }
        return KaoriosFramework.DEFAULT_MANAGER_PACKAGE;
    }
    private static final AdvancedPolicyService sInstance = new AdvancedPolicyService();
    private static final AtomicReference<AdvancedPolicySnapshot> sSnapshot =
            new AtomicReference<>(AdvancedPolicySnapshot.EMPTY);
    private static final Object sRefreshLock = new Object();
    private static volatile String sLastTimeToken = null;
    private static volatile android.os.HandlerThread sWatcherThread = null;
    private static volatile android.os.Handler sWatcherHandler = null;
    private static volatile android.database.ContentObserver sObserver = null;
    private static volatile InitState sInitState = InitState.UNINITIALIZED;
    private static volatile boolean sServiceRegistered = false;
    private static volatile boolean sObserverRegistered = false;
    private static volatile boolean sSnapshotLoaded = false;
    private static volatile boolean sRetryScheduled = false;
    private static volatile boolean sRegistrationRetryScheduled = false;
    private static volatile int sRegistrationRetryCount = 0;
    private static volatile String sLastRegistrationError = null;
    private static volatile boolean sInitialRefreshRetryScheduled = false;
    private static volatile int sInitialRefreshRetryCount = 0;

    private static void ensureWatcherThreadLocked() {
        if (sWatcherThread == null) {
            try {
                sWatcherThread = new android.os.HandlerThread("KaoriosPolicyWatcher");
                sWatcherThread.start();
                sWatcherHandler = new android.os.Handler(sWatcherThread.getLooper());
            } catch (Throwable ignored) {
            }
        }
    }

    private static void scheduleRegistrationRetry(final ContentResolver cr) {
        android.os.Handler handler = sWatcherHandler;
        if (handler != null && !sRegistrationRetryScheduled && sRegistrationRetryCount < MAX_REGISTRATION_RETRIES) {
            sRegistrationRetryScheduled = true;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    synchronized (sRefreshLock) {
                        sRegistrationRetryScheduled = false;
                        if (sServiceRegistered || sInitState == InitState.READY) return;
                        initSystemServer(cr);
                    }
                }
            }, REGISTRATION_RETRY_DELAY_MS);
        }
    }

    private static void scheduleInitialRefreshRetry(final ContentResolver cr) {
        android.os.Handler handler = sWatcherHandler;
        if (handler != null && !sInitialRefreshRetryScheduled && sInitialRefreshRetryCount < MAX_INITIAL_REFRESH_RETRIES) {
            sInitialRefreshRetryScheduled = true;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    synchronized (sRefreshLock) {
                        sInitialRefreshRetryScheduled = false;
                        if (sSnapshotLoaded && sObserverRegistered) return;
                        sInitialRefreshRetryCount++;
                        ContentResolver retryCr = cr != null
                                ? cr : KaoriosFramework.obtainContentResolver();
                        if (retryCr == null) {
                            if (sInitialRefreshRetryCount < MAX_INITIAL_REFRESH_RETRIES) {
                                scheduleInitialRefreshRetry(null);
                            }
                            return;
                        }
                        initSystemServer(retryCr);
                    }
                }
            }, INITIAL_REFRESH_RETRY_DELAY_MS);
        }
    }

    public static void initSystemServer(ContentResolver cr) {
        if (sInitState == InitState.READY) return;
        synchronized (sRefreshLock) {
            if (sInitState == InitState.READY) return;
            try {
                ensureWatcherThreadLocked();

                if (!sServiceRegistered && sInitState != InitState.REGISTRATION_FAILED) {
                    boolean added = ServiceManagerBridge.addService(
                            ServiceManagerBridge.ADVANCED_POLICY_SERVICE,
                            sInstance.asBinder());
                    if (!added) {
                        sRegistrationRetryCount++;
                        sLastRegistrationError = "ServiceManager.addService returned false or threw exception";
                        if (sRegistrationRetryCount < MAX_REGISTRATION_RETRIES) {
                            sInitState = InitState.UNINITIALIZED;
                            scheduleRegistrationRetry(cr);
                        } else {
                            sInitState = InitState.REGISTRATION_FAILED;
                        }
                    } else {
                        sServiceRegistered = true;
                        sRegistrationRetryCount = 0;
                        sRegistrationRetryScheduled = false;
                        sLastRegistrationError = null;
                        sInitState = InitState.SERVICE_REGISTERED;
                    }
                }

                if (cr == null) {
                    cr = KaoriosFramework.obtainContentResolver();
                }

                if (cr != null) {
                    final ContentResolver finalCr = cr;
                    if (!sObserverRegistered) {
                        try {
                            ensureWatcherThreadLocked();

                            sObserver = new android.database.ContentObserver(sWatcherHandler) {
                                @Override
                                public void onChange(boolean selfChange) {
                                    refreshConfiguration(finalCr);
                                }

                                @Override
                                public void onChange(boolean selfChange, android.net.Uri uri) {
                                    refreshConfiguration(finalCr);
                                }
                            };

                            android.net.Uri uri = android.provider.Settings.Global.getUriFor(
                                    KaoriosFramework.KAORIOS_TIME);
                            if (uri != null) {
                                finalCr.registerContentObserver(uri, false, sObserver);
                                sObserverRegistered = true;
                                if (sServiceRegistered) {
                                    sInitState = InitState.OBSERVER_REGISTERED;
                                }
                            }
                            try {
                                android.net.Uri customRomHideUri =
                                        android.provider.Settings.Global.getUriFor(KaoriosFramework.CUSTOM_ROM_HIDE);
                                if (customRomHideUri != null) {
                                    finalCr.registerContentObserver(customRomHideUri, false, sObserver);
                                }
                                android.net.Uri customRomHideSecureUri =
                                        android.provider.Settings.Secure.getUriFor(KaoriosFramework.CUSTOM_ROM_HIDE);
                                if (customRomHideSecureUri != null) {
                                    finalCr.registerContentObserver(customRomHideSecureUri, false, sObserver);
                                }
                            } catch (Throwable ignored) {
                            }
                        } catch (Throwable ignored) {
                        }
                    }

                    RefreshResult res = refreshConfiguration(finalCr);
                    if (res == RefreshResult.SUCCESS) {
                        sSnapshotLoaded = true;
                        if (sObserverRegistered) {
                            sInitialRefreshRetryCount = 0;
                            sInitialRefreshRetryScheduled = false;
                        }
                    }
                    if (!sSnapshotLoaded || !sObserverRegistered) {
                        scheduleInitialRefreshRetry(finalCr);
                    }
                } else if (!sSnapshotLoaded || !sObserverRegistered) {
                    scheduleInitialRefreshRetry(null);
                }
            } catch (Throwable ignored) {
            }
            if (sServiceRegistered && sObserverRegistered && sSnapshotLoaded) {
                sInitState = InitState.READY;
            }
        }
    }

    public static final class SettingDecision {
        public enum Type {
            STOCK,
            VALUE,
            REMOVE
        }

        public static final SettingDecision STOCK = new SettingDecision(Type.STOCK, null);
        public static final SettingDecision REMOVE = new SettingDecision(Type.REMOVE, null);

        public final Type type;
        public final String value;

        private SettingDecision(Type type, String value) {
            this.type = type;
            this.value = value;
        }

        public static SettingDecision valueOf(String value) {
            return new SettingDecision(Type.VALUE, value);
        }

        public SettingDecisionParcel toParcel() {
            if (type == Type.VALUE) {
                return SettingDecisionParcel.valueOf(value);
            } else if (type == Type.REMOVE) {
                return SettingDecisionParcel.REMOVE;
            } else {
                return SettingDecisionParcel.STOCK;
            }
        }
    }

    public AdvancedPolicyService() {}

    public static AdvancedPolicyService getInstance() {
        return sInstance;
    }

    public static AdvancedPolicySnapshot getSnapshot() {
        return sSnapshot.get();
    }

    public static void setSnapshot(AdvancedPolicySnapshot snapshot) {
        sSnapshot.set(snapshot != null ? snapshot : AdvancedPolicySnapshot.EMPTY);
    }

    public static void resetForTest() {
        synchronized (sRefreshLock) {
            sInitState = InitState.UNINITIALIZED;
            sServiceRegistered = false;
            sObserverRegistered = false;
            sSnapshotLoaded = false;
            sRetryScheduled = false;
            sRegistrationRetryScheduled = false;
            sRegistrationRetryCount = 0;
            sLastRegistrationError = null;
            sInitialRefreshRetryScheduled = false;
            sInitialRefreshRetryCount = 0;
            sSnapshot.set(AdvancedPolicySnapshot.EMPTY);
            sLastTimeToken = null;
            if (sWatcherThread != null) {
                try {
                    sWatcherThread.quit();
                } catch (Throwable ignored) {
                }
            }
            sWatcherThread = null;
            sWatcherHandler = null;
            sObserver = null;
        }
    }

    public static InitState getInitState() {
        return sInitState;
    }

    public static boolean isServiceRegistered() {
        return sServiceRegistered;
    }

    public static boolean isObserverRegistered() {
        return sObserverRegistered;
    }

    public static boolean isSnapshotLoaded() {
        return sSnapshotLoaded;
    }

    public static int getRegistrationRetryCount() {
        return sRegistrationRetryCount;
    }

    public static int getInitialRefreshRetryCount() {
        return sInitialRefreshRetryCount;
    }

    public static String getLastRegistrationError() {
        return sLastRegistrationError;
    }

    /**
     * Authenticates Binder caller before evaluating per-app spoofs.
     * Note: On Android, SettingsProvider typically runs under shared UID 1000 (SYSTEM_UID).
     * Binder UID alone cannot distinguish between different processes under UID 1000;
     * authoritative isolation between processes under UID 1000 relies on SELinux
     * service_manager find rules (kaorios_advanced_policy_service).
     */
    public static boolean isTrustedCaller(int ipcCallerUid) {
        if (ipcCallerUid == Process.SYSTEM_UID || ipcCallerUid == Process.ROOT_UID) {
            return true;
        }
        String[] packages = packagesForUid(ipcCallerUid);
        if (packages != null) {
            for (String pkg : packages) {
                if ("com.android.providers.settings".equals(pkg)
                        || "android".equals(pkg)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public AdvancedPolicyRuntimeStatus getRuntimeStatus() {
        AdvancedPolicySnapshot snapshot = getSnapshot();
        int uid = Binder.getCallingUid();
        if (uid != Process.SYSTEM_UID && uid != Process.ROOT_UID) {
            String[] packages = packagesForUid(uid);
            // A randomized manager replaces the default. Shared application UIDs are not trusted.
            if (packages == null || packages.length != 1
                    || (!snapshot.managerPackage.equals(packages[0])
                        && !HmaPolicy.isAweYukiManagerPackage(packages[0]))) return null;
        }
        return new AdvancedPolicyRuntimeStatus(sSnapshotLoaded, snapshot.enabled, snapshot.generationToken);
    }

    @Override
    public SettingDecisionParcel evaluateSetting(int callingUid, String namespace, String name) {
        int ipcCallerUid = Binder.getCallingUid();
        if (!isTrustedCaller(ipcCallerUid)) {
            return SettingDecisionParcel.STOCK;
        }
        SettingDecision decision = evaluateSettingInternal(callingUid, namespace, name);
        if (decision.type == SettingDecision.Type.VALUE) {
            return SettingDecisionParcel.valueOf(decision.value);
        } else if (decision.type == SettingDecision.Type.REMOVE) {
            return SettingDecisionParcel.REMOVE;
        } else {
            return SettingDecisionParcel.STOCK;
        }
    }

    public static SettingDecision evaluateSettingDirect(int callingUid, String namespace, String name) {
        return evaluateSettingInternal(callingUid, namespace, name);
    }

    private static SettingDecision evaluateSettingInternal(int callingUid, String namespace, String name) {
        // 1. Probe check using same production path (works regardless of advanced state)
        if (AdvancedSettingsProbe.isProbe(namespace, name)) {
            AdvancedSettingsProbe.onShouldRemoveSetting(namespace, name);
            String probeResp = AdvancedSettingsProbe.filterSettingValue(namespace, name);
            if (probeResp != null) {
                return SettingDecision.valueOf(probeResp);
            }
            return SettingDecision.STOCK;
        }

        AdvancedPolicySnapshot snapshot = sSnapshot.get();
        if (!snapshot.enabled) {
            return SettingDecision.STOCK;
        }

        // 2. Caller identity check: system/root callers never spoofed
        if (callingUid <= 0 || (callingUid % 100000) < Process.FIRST_APPLICATION_UID) {
            return SettingDecision.STOCK;
        }

        // 3. Resolve caller packages
        String[] packages = packagesForUid(callingUid);
        if (packages == null || packages.length == 0) {
            return SettingDecision.STOCK;
        }
        String effectiveManager = effectiveManagerPackage(
            snapshot.hmaPolicy != null ? snapshot.hmaPolicy.managerPackage : null
        );
        for (String pkg : packages) {
            if (effectiveManager.equals(pkg) || HmaPolicy.isAweYukiManagerPackage(pkg)) {
                return SettingDecision.STOCK;
            }
        }
        // Shared UID: do not leak spoof across different packages sharing the same UID
        if (packages.length != 1) {
            return SettingDecision.STOCK;
        }

        // 4. Check HMA setting replacements (handles replacement and removal)
        HmaPolicy.SettingReplacement rep = HmaPolicyEngine.getSettingReplacement(
                snapshot.hmaPolicy, callingUid, callingUid / 100000, namespace, name);
        if (rep != null) {
            if (rep.value == null) {
                return SettingDecision.REMOVE;
            }
            return SettingDecision.valueOf(rep.value);
        }

        return SettingDecision.STOCK;
    }

    public static android.os.Bundle filterSettingsCall(String method, String name) {
        try {
            if (method == null || name == null || !method.startsWith("GET_")) {
                return null;
            }
            String namespace;
            if ("GET_global".equals(method)) {
                namespace = "global";
            } else if ("GET_secure".equals(method)) {
                namespace = "secure";
            } else if ("GET_system".equals(method)) {
                namespace = "system";
            } else {
                return null;
            }

            final int originalCallingUid = Binder.getCallingUid();
            // Boot-time Settings reads must never call back into system_server.
            if ((originalCallingUid <= 0
                    || (originalCallingUid % 100000) < Process.FIRST_APPLICATION_UID)
                    && !AdvancedSettingsProbe.isProbe(namespace, name)) {
                return null;
            }
            IAdvancedPolicyService service = AdvancedPolicyClient.getService();
            if (service == null) {
                // Fail closed to stock provider path when Binder service is unavailable.
                // In production SettingsProvider, local process snapshot is not authoritative.
                return null;
            }

            SettingDecisionParcel decision;
            try {
                decision = service.evaluateSetting(originalCallingUid, namespace, name);
            } catch (Throwable t) {
                return null;
            }

            if (decision == null || decision.type == SettingDecisionParcel.TYPE_STOCK) {
                return null;
            }
            if (decision.type == SettingDecisionParcel.TYPE_REMOVE) {
                android.os.Bundle empty = new android.os.Bundle();
                empty.putString("value", null);
                return empty;
            }
            if (decision.type == SettingDecisionParcel.TYPE_VALUE) {
                android.os.Bundle result = new android.os.Bundle();
                result.putString("value", decision.value);
                return result;
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void scheduleTornRetry(final ContentResolver cr) {
        if (cr == null) return;
        if (sWatcherHandler == null) {
            synchronized (sRefreshLock) {
                ensureWatcherThreadLocked();
            }
        }
        android.os.Handler handler = sWatcherHandler;
        if (handler != null && !sRetryScheduled) {
            sRetryScheduled = true;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    sRetryScheduled = false;
                    refreshConfiguration(cr);
                }
            }, 300L);
        }
    }

    /**
     * Refreshes the active snapshot from Settings.Global in a single atomic transaction.
     * This method MUST ONLY be called at safe boundaries (e.g., initSystemServer or observer),
     * and NEVER inside SettingsProvider.call().
     */
    private static String readGlobalFresh(ContentResolver cr, String name) {
        if (cr == null || name == null) return null;
        try {
            return android.provider.Settings.Global.getString(cr, name);
        } catch (Throwable failure) {
            throw new SettingsReadFailure(failure);
        }
    }

    private static final class SettingsReadFailure extends RuntimeException {
        SettingsReadFailure(Throwable cause) {
            super(cause);
        }
    }

    private static Set<String> parseLegacyHideCallers(String raw) throws Exception {
        if (raw == null || raw.trim().isEmpty()) return Collections.emptySet();
        Set<String> callers = new HashSet<>();
        if (!raw.trim().startsWith("{")) {
            for (String packageName : raw.split(",")) {
                if (!packageName.trim().isEmpty()) callers.add(packageName.trim());
            }
        } else {
            org.json.JSONObject root = new org.json.JSONObject(raw);
            java.util.Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String packageName = keys.next();
                org.json.JSONObject config = root.optJSONObject(packageName);
                if (config != null && config.optBoolean("hideapp", false)) callers.add(packageName);
            }
        }
        return callers;
    }

    public static RefreshResult refreshConfiguration(ContentResolver cr) {
        if (cr == null) return RefreshResult.READ_FAILURE;
        synchronized (sRefreshLock) {
            try {
                String tokenBefore = readGlobalFresh(cr, KaoriosFramework.KAORIOS_TIME);
                if (tokenBefore == null) {
                    return RefreshResult.READ_FAILURE;
                }
                String managerPkg = readGlobalFresh(cr, KaoriosFramework.KAORIOS_MANAGER_PACKAGE);
                if (!KaoriosFramework.isValidPackageName(managerPkg)) {
                    managerPkg = KaoriosFramework.DEFAULT_MANAGER_PACKAGE;
                }
                String hmaRaw = readGlobalFresh(cr, KaoriosFramework.KAORIOS_HMA_CONFIG);
                String hideRaw = readGlobalFresh(cr, KaoriosFramework.KAORIOS_HIDE_DEV);
                String customRomHideRaw = readGlobalFresh(cr, KaoriosFramework.CUSTOM_ROM_HIDE);
                boolean customRomHide = customRomHideRaw != null
                        ? KaoriosFramework.parseKaoriosBoolean(customRomHideRaw, false)
                        : HideAppListUtils.isCustomRomHideEnabled(cr);

                String tokenAfter = readGlobalFresh(cr, KaoriosFramework.KAORIOS_TIME);

                if (tokenAfter == null || !tokenBefore.equals(tokenAfter)) {
                    // Generation race / torn update detected. Discard candidate and keep LKG.
                    scheduleTornRetry(cr);
                    return RefreshResult.TORN_GENERATION;
                }

                HmaPolicy.CompiledPolicy compiledHma = HmaPolicy.compilePolicy(hmaRaw, managerPkg);
                Set<String> hideCallers = parseLegacyHideCallers(hideRaw);

                sSnapshot.set(new AdvancedPolicySnapshot(true, compiledHma,
                        hideCallers, tokenAfter, managerPkg, customRomHide));
                sLastTimeToken = tokenAfter;
                sSnapshotLoaded = true;
                return RefreshResult.SUCCESS;
            } catch (SettingsReadFailure failure) {
                return RefreshResult.READ_FAILURE;
            } catch (Throwable t) {
                // Keep last-known-good snapshot on compilation/validation failure
                return RefreshResult.INVALID_CONFIG;
            }
        }
    }

    private static String[] packagesForUid(int uid) {
        try {
            IPackageManager pm = ActivityThread.getPackageManager();
            return pm != null ? pm.getPackagesForUid(uid) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
