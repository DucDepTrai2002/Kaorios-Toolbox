package android.security.kaorios;

import android.app.Application;
import android.content.Context;
import android.os.Process;
import android.os.SystemProperties;
import android.util.Log;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Process-local Play Integrity property installer backed by {@code libkaoripif.so}.
 *
 * The native library replaces the calling process's Bionic {@code prop_area}
 * mappings in place. Loading it therefore has to be gated on the exact process
 * that is meant to observe the spoofed properties.
 *
 * Execution gates, in order:
 * <ul>
 *   <li>context available and target matches {@code com.google.android.gms}
 *       ({@code com.google.android.gms.unstable}) or {@code com.android.vending}
 *       ({@code com.android.vending})</li>
 *   <li>non-system UID ({@code uid % 100000 >= 10000})</li>
 *   <li>{@code ApplicationInfo.uid} equal to {@code Process.myUid()}</li>
 *   <li>class loader {@code java.lang.BootClassLoader}</li>
 *   <li>kill switch {@code persist.sys.projectryu.pif_native != "0"}</li>
 * </ul>
 *
 * When the native install fails the caller falls back to
 * {@link #installPropertyOverrides}, so a rejected gate degrades to Java-level
 * spoofing instead of losing the whole override set.
 *
 * @hide
 */
public final class KaoriosPifInstaller {
    private static final String TAG = "KaoriosPifInstaller";

    /** Kill switch {@code persist.sys.projectryu.pif_native} set to "0". */
    public static final int ERROR_KILL_SWITCH = -0x15;      // -21
    /** Context, package, process, UID, or linkage mismatch. */
    public static final int ERROR_SECURITY_GATE = -0x16;    // -22
    /** Class loader is not {@code java.lang.BootClassLoader}. */
    public static final int ERROR_CLASS_LOADER = -0x17;     // -23
    /** Library load or JNI invocation failure. */
    public static final int ERROR_LIBRARY_LOAD = -0x14;     // -20

    private static volatile Context sContext;
    private static volatile boolean sLibraryLoadAttempted = false;
    private static volatile boolean sLibraryLoaded = false;
    private static volatile boolean sInstalled = false;

    private static final ThreadLocal<Boolean> sPropertyHookActive =
            new ThreadLocal<Boolean>() {
                @Override
                protected Boolean initialValue() {
                    return Boolean.FALSE;
                }
            };

    private static volatile Map<String, String> sFallbackPropertyOverrides = Collections.emptyMap();

    private KaoriosPifInstaller() {
    }

    public static void setContext(Context context) {
        if (context != null) {
            sContext = context;
        }
    }

    public static Context getContext() {
        return sContext;
    }

    private static boolean isAllowedTarget(String packageName, String processName) {
        return ("com.google.android.gms".equals(packageName)
                    && "com.google.android.gms.unstable".equals(processName))
                || ("com.android.vending".equals(packageName)
                    && "com.android.vending".equals(processName));
    }

    /**
     * Installs native property overrides into the calling process's prop_area
     * mappings. Returns a positive count of installed properties on success, or
     * one of the {@code ERROR_*} values.
     */
    public static synchronized int installNativePif(String[] keys, String[] values) {
        Context context = sContext;
        if (context == null) {
            return ERROR_SECURITY_GATE;
        }

        if (!isAllowedTarget(context.getPackageName(), Application.getProcessName())) {
            return ERROR_SECURITY_GATE;
        }

        int myUid = Process.myUid();
        if ((myUid % 100000) < 10000) {
            return ERROR_SECURITY_GATE;
        }

        if (context.getApplicationInfo() == null || context.getApplicationInfo().uid != myUid) {
            return ERROR_SECURITY_GATE;
        }

        ClassLoader cl = KaoriosPifInstaller.class.getClassLoader();
        if (cl != null && !"java.lang.BootClassLoader".equals(cl.getClass().getName())) {
            Log.w(TAG, "ClassLoader check failed");
            return ERROR_CLASS_LOADER;
        }

        if ("0".equals(SystemProperties.get("persist.sys.projectryu.pif_native", "1"))) {
            return ERROR_KILL_SWITCH;
        }

        if (!sLibraryLoadAttempted) {
            sLibraryLoadAttempted = true;
            sLibraryLoaded = loadNativeLibrary();
        }

        if (!sLibraryLoaded) {
            return ERROR_LIBRARY_LOAD;
        }

        try {
            int result = nativeInstallPif(keys, values);
            if (result > 0) {
                sInstalled = true;
            }
            return result;
        } catch (LinkageError | RuntimeException e) {
            Log.e(TAG, "Native PIF entry failed", e);
            return ERROR_LIBRARY_LOAD;
        }
    }

    private static boolean loadNativeLibrary() {
        String abiDir = Process.is64Bit() ? "lib64/" : "lib/";
        for (String path : new String[] {
                "/system_ext/" + abiDir + "libkaoripif.so",
                "/system/" + abiDir + "libkaoripif.so"
        }) {
            try {
                System.load(path);
                return true;
            } catch (Throwable ignored) {
            }
        }
        try {
            System.loadLibrary("kaoripif");
            return true;
        } catch (Throwable e) {
            Log.e(TAG, "Native PIF library unavailable; Java hooks remain active", e);
            return false;
        }
    }

    private static native int nativeInstallPif(String[] keys, String[] values);

    /**
     * Records the override set used by the Java-level fallback.
     */
    public static boolean installPropertyOverrides(String[] keys, String[] values) {
        if (keys == null || values == null || keys.length != values.length) {
            return false;
        }
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            String v = values[i];
            if (k == null || v == null) {
                return false;
            }
            map.put(k, v);
        }
        sFallbackPropertyOverrides = Collections.unmodifiableMap(map);
        return true;
    }

    public static String getSpoofedProperty(String key) {
        if (key == null || Boolean.TRUE.equals(sPropertyHookActive.get())) {
            return null;
        }
        sPropertyHookActive.set(Boolean.TRUE);
        try {
            return sFallbackPropertyOverrides.get(key);
        } finally {
            sPropertyHookActive.set(Boolean.FALSE);
        }
    }

    public static String getSpoofedHandleProperty(Object handle) {
        if (handle == null) return null;
        return getSpoofedProperty(handle.toString());
    }

    public static boolean isInstalled() {
        return sInstalled;
    }

    public static boolean isLibraryLoaded() {
        return sLibraryLoaded;
    }

    public static void resetStateForTest() {
        sContext = null;
        sLibraryLoadAttempted = false;
        sLibraryLoaded = false;
        sInstalled = false;
        sFallbackPropertyOverrides = Collections.emptyMap();
    }
}
