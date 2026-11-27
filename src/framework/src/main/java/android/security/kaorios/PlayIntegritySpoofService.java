package android.security.kaorios;

import android.app.ActivityThread;
import android.os.Build;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.text.TextUtils;
import android.util.JsonReader;
import android.util.Log;

import java.io.StringReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimal per-process Play Integrity Fix spoofing for DroidGuard
 * ({@code com.google.android.gms.unstable}) and Play Store ({@code com.android.vending}).
 *
 * <p>Reads configuration through {@link SettingsHelper} ({@code Settings.Global} canonical,
 * {@code Settings.Secure} fallback; pure reads without write side effects) and applies
 * core identity fields to {@link Build} / {@link Build.VERSION} and in-process Bionic
 * properties via {@link KaoriosPifInstaller}.
 *
 * @hide
 */
public final class PlayIntegritySpoofService {
    private static final String TAG = "PIF";

    private static final long LOAD_RETRY_INTERVAL_MS = 5000;

    private static final String DROIDGUARD_PROCESS = "com.google.android.gms.unstable";
    private static final String VENDING_PROCESS = "com.android.vending";

    private static PlayIntegritySpoofService sInstance;

    private static final Object sUnsafeLock = new Object();
    private static boolean sUnsafeLookedUp;
    private static Object sUnsafe;
    private static Method sPutObject;
    private static Method sPutInt;
    private static Method sPutLong;
    private static Method sPutBoolean;
    private static Field sFieldOffset;
    private static Method sFieldGetOffset;

    private volatile String mCurrentProcess;
    private final Map<String, String> mBuildFields = new ConcurrentHashMap<>();
    private final Map<String, String> mSystemProperties = new ConcurrentHashMap<>();

    private volatile boolean mConfigLoaded = false;
    private volatile boolean mLoadFailureLogged = false;
    private volatile long mLastLoadAttempt = 0;

    private PlayIntegritySpoofService() {}

    public static synchronized PlayIntegritySpoofService getInstance() {
        if (sInstance == null) {
            sInstance = new PlayIntegritySpoofService();
            sInstance.loadConfig();
        }
        return sInstance;
    }

    private void ensureLoaded() {
        if (mConfigLoaded || !canLoadNow()) return;
        synchronized (this) {
            if (mConfigLoaded) return;
            final long now = SystemClock.uptimeMillis();
            if (mLastLoadAttempt != 0 && now - mLastLoadAttempt < LOAD_RETRY_INTERVAL_MS) {
                return;
            }
            loadConfig();
        }
    }

    private static boolean canLoadNow() {
        return !ActivityThread.isSystem()
                || "1".equals(SystemProperties.get("sys.boot_completed"));
    }

    public synchronized void loadConfig() {
        mLastLoadAttempt = SystemClock.uptimeMillis();
        mBuildFields.clear();
        mSystemProperties.clear();
        mConfigLoaded = false;

        String content = SettingsHelper.getPifConfig();
        if (content == null || content.isEmpty()) {
            if (!mLoadFailureLogged) {
                mLoadFailureLogged = true;
                Log.w(TAG, "No PIF config available yet");
            }
            return;
        }

        try {
            String trimmed = content.trim();
            if (trimmed.startsWith("{")) {
                parseJson(trimmed);
            } else {
                parseProp(trimmed);
            }

            deriveFieldsFromFingerprint();
            deriveSecurityPatchFromBuildId();
            mapBuildFieldsToProperties();

            mLoadFailureLogged = false;
            mConfigLoaded = true;
            Log.i(TAG, "PIF config loaded, fields=" + mBuildFields.size()
                    + ", props=" + mSystemProperties.size());
        } catch (Throwable e) {
            Log.e(TAG, "Failed to load PIF config", e);
        }
    }

    /**
     * Fills missing Build sub-fields from FINGERPRINT
     * ({@code brand/product/device:release/id/incremental:type/tags}).
     */
    private void deriveFieldsFromFingerprint() {
        String fp = mBuildFields.get("FINGERPRINT");
        if (fp == null) return;
        int colon = fp.indexOf(':');
        if (colon < 0) return;
        String[] head = fp.substring(0, colon).split("/");
        String[] rest = fp.substring(colon + 1).split("/");
        if (rest.length < 4) return;
        String[] incrementalAndType = rest[2].split(":");
        if (incrementalAndType.length != 2) return;

        if (head.length == 3) {
            mBuildFields.putIfAbsent("BRAND", head[0]);
            mBuildFields.putIfAbsent("PRODUCT", head[1]);
            mBuildFields.putIfAbsent("DEVICE", head[2]);
        }
        mBuildFields.putIfAbsent("RELEASE", rest[0]);
        mBuildFields.putIfAbsent("ID", rest[1]);
        mBuildFields.putIfAbsent("INCREMENTAL", incrementalAndType[0]);
        mBuildFields.putIfAbsent("TYPE", incrementalAndType[1]);
        mBuildFields.putIfAbsent("TAGS", rest[3]);
    }

    private void deriveSecurityPatchFromBuildId() {
        if (TextUtils.isEmpty(mBuildFields.get("SECURITY_PATCH"))) {
            final String patch = securityPatchFromBuildId(mBuildFields.get("ID"));
            if (patch != null) {
                mBuildFields.put("SECURITY_PATCH", patch);
            }
        }
    }

    private static String securityPatchFromBuildId(String buildId) {
        if (buildId == null) return null;
        final int firstDot = buildId.indexOf('.');
        final int secondDot = firstDot < 0 ? -1 : buildId.indexOf('.', firstDot + 1);
        if (firstDot < 0 || secondDot != firstDot + 7) return null;
        final String yymmdd = buildId.substring(firstDot + 1, secondDot);
        for (int i = 0; i < yymmdd.length(); i++) {
            final char c = yymmdd.charAt(i);
            if (c < '0' || c > '9') return null;
        }
        final int month = Integer.parseInt(yymmdd.substring(2, 4));
        final int day = Integer.parseInt(yymmdd.substring(4, 6));
        if (month < 1 || month > 12 || day < 1 || day > 31) return null;
        return "20" + yymmdd.substring(0, 2) + "-" + yymmdd.substring(2, 4) + "-"
                + yymmdd.substring(4, 6);
    }

    private void parseProp(String content) {
        for (String line : content.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;

            int eqIdx = line.indexOf('=');
            if (eqIdx <= 0) continue;

            String key = line.substring(0, eqIdx).trim();
            String value = line.substring(eqIdx + 1).trim();

            int commentIdx = value.indexOf('#');
            if (commentIdx >= 0) {
                value = value.substring(0, commentIdx).trim();
            }
            if (!value.isEmpty()) {
                processKeyValue(key, value);
            }
        }
    }

    private void parseJson(String content) {
        try (JsonReader reader = new JsonReader(new StringReader(content))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                String value;
                switch (reader.peek()) {
                    case BOOLEAN:
                        value = String.valueOf(reader.nextBoolean());
                        break;
                    case NULL:
                        reader.nextNull();
                        continue;
                    default:
                        value = reader.nextString();
                        break;
                }
                processKeyValue(key, value);
            }
            reader.endObject();
        } catch (Exception e) {
            Log.e(TAG, "Failed to parse JSON config", e);
        }
    }

    private void processKeyValue(String key, String value) {
        if (key == null || value == null) return;
        switch (key) {
            // Retired per-config options are ignored so legacy payloads stay harmless;
            // process gating uses SettingsHelper Global flags instead.
            case "verboseLogs":
            case "VERBOSE_LOGS":
            case "DEBUG":
            case "spoofBuild":
            case "spoofProps":
            case "spoofGms":
            case "spoofVending":
            case "spoofPlayStore":
            case "spoofProvider":
            case "spoofSignature":
            case "spoofVendingFinger":
            case "spoofVendingBuild":
            case "spoofVendingProfile":
            case "spoofVendingSdk":
            case "spoofPhotos":
                break;
            case "FIRST_API_LEVEL":
                if (!value.isEmpty()) {
                    mBuildFields.putIfAbsent("DEVICE_INITIAL_SDK_INT", value);
                }
                break;
            case "DEVICE_INITIAL_SDK_INT":
                if (!value.isEmpty()) {
                    mBuildFields.put("DEVICE_INITIAL_SDK_INT", value);
                }
                break;
            default:
                if (key.contains(".") || key.startsWith("*")) {
                    mSystemProperties.put(key, value);
                } else {
                    mBuildFields.put(key, value);
                }
                break;
        }
    }

    private void mapBuildFieldsToProperties() {
        String fp = mBuildFields.get("FINGERPRINT");
        putPropIfAbsent("ro.build.fingerprint", fp);
        putPropIfAbsent("*.build.fingerprint", fp);

        String patch = mBuildFields.get("SECURITY_PATCH");
        putPropIfAbsent("ro.build.version.security_patch", patch);
        putPropIfAbsent("*.security_patch", patch);

        putProductProps("manufacturer", mBuildFields.get("MANUFACTURER"));
        putProductProps("brand", mBuildFields.get("BRAND"));
        putProductProps("model", mBuildFields.get("MODEL"));
        putProductProps("name", mBuildFields.get("PRODUCT"));
        putProductProps("device", mBuildFields.get("DEVICE"));

        String firstApi = mBuildFields.get("DEVICE_INITIAL_SDK_INT");
        putPropIfAbsent("ro.product.first_api_level", firstApi);
        putPropIfAbsent("ro.board.first_api_level", firstApi);

        String id = mBuildFields.get("ID");
        putPropIfAbsent("ro.build.id", id);
        putPropIfAbsent("*.build.id", id);

        String release = mBuildFields.get("RELEASE");
        putPropIfAbsent("ro.build.version.release", release);
        putPropIfAbsent("*.build.version.release", release);

        String incremental = mBuildFields.get("INCREMENTAL");
        putPropIfAbsent("ro.build.version.incremental", incremental);
        putPropIfAbsent("*.build.version.incremental", incremental);

        putPropIfAbsent("ro.build.type", mBuildFields.get("TYPE"));
        putPropIfAbsent("ro.build.tags", mBuildFields.get("TAGS"));

        // Emulate bootloader locked and verified boot state (Bionic FakeLock).
        putPropIfAbsent("ro.boot.flash.locked", "1");
        putPropIfAbsent("ro.boot.verifiedbootstate", "green");
        putPropIfAbsent("ro.boot.vbmeta.device_state", "locked");
    }

    private void putProductProps(String suffix, String value) {
        putPropIfAbsent("ro.product." + suffix, value);
        putPropIfAbsent("ro.product.*." + suffix, value);
        putPropIfAbsent("*.product." + suffix, value);
    }

    private void putPropIfAbsent(String prop, String value) {
        if (value != null && !value.isEmpty() && !mSystemProperties.containsKey(prop)) {
            mSystemProperties.put(prop, value);
        }
    }

    public boolean shouldSpoof(String processName) {
        if (!isDroidGuard(processName) && !isVending(processName)) {
            return false;
        }
        ensureLoaded();
        if (!mConfigLoaded) return false;
        return isDroidGuard(processName) ? isSpoofGmsEnabled() : isSpoofVendingEnabled();
    }

    public boolean isDroidGuard(String processName) {
        return DROIDGUARD_PROCESS.equals(processName);
    }

    public boolean isVending(String processName) {
        return VENDING_PROCESS.equals(processName);
    }

    public void apply(String processName) {
        if (!shouldSpoof(processName)) {
            return;
        }
        spoofBuildFields(processName);
        spoofProps(processName);
    }

    public void spoofBuildFields(String processName) {
        mCurrentProcess = processName;
        boolean isDroidGuard = isDroidGuard(processName);
        boolean isVending = isVending(processName);
        if (!isDroidGuard && !isVending) return;

        ensureLoaded();
        if (!mConfigLoaded) return;

        String logSuffix = isVending ? "PS" : "DG";
        for (Map.Entry<String, String> entry : mBuildFields.entrySet()) {
            String fieldName = entry.getKey();
            if ("SDK_INT".equals(fieldName) || (isVending && "RELEASE".equals(fieldName))) {
                continue;
            }
            spoofField(fieldName, entry.getValue(), logSuffix);
        }
    }

    private static boolean initUnsafe() {
        synchronized (sUnsafeLock) {
            if (sUnsafeLookedUp) {
                return sUnsafe != null && sPutObject != null
                        && (sFieldOffset != null || sFieldGetOffset != null);
            }
            sUnsafeLookedUp = true;

            try {
                Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
                Object unsafe = null;
                for (String name : new String[] { "theUnsafe", "THE_ONE" }) {
                    try {
                        Field f = unsafeClass.getDeclaredField(name);
                        f.setAccessible(true);
                        unsafe = f.get(null);
                        if (unsafe != null) break;
                    } catch (Throwable ignored) {
                    }
                }
                if (unsafe == null) {
                    try {
                        unsafe = unsafeClass.getMethod("getUnsafe").invoke(null);
                    } catch (Throwable ignored) {
                    }
                }
                if (unsafe == null) {
                    return false;
                }

                sPutObject = unsafeClass.getMethod("putObject",
                        Object.class, long.class, Object.class);
                sPutInt = unsafeClass.getMethod("putInt", Object.class, long.class, int.class);
                sPutLong = unsafeClass.getMethod("putLong", Object.class, long.class, long.class);
                try {
                    sPutBoolean = unsafeClass.getMethod("putBoolean",
                            Object.class, long.class, boolean.class);
                } catch (NoSuchMethodException ignored) {
                }
                sUnsafe = unsafe;
            } catch (Throwable t) {
                sUnsafe = null;
                return false;
            }

            try {
                Field f = Field.class.getDeclaredField("offset");
                f.setAccessible(true);
                sFieldOffset = f;
            } catch (Throwable ignored) {
            }
            if (sFieldOffset == null) {
                try {
                    Method m = Field.class.getDeclaredMethod("getOffset");
                    m.setAccessible(true);
                    sFieldGetOffset = m;
                } catch (Throwable ignored) {
                }
            }
            return sFieldOffset != null || sFieldGetOffset != null;
        }
    }

    private static long fieldOffset(Field field) throws ReflectiveOperationException {
        if (sFieldOffset != null) {
            return ((Number) sFieldOffset.get(field)).longValue();
        }
        return ((Number) sFieldGetOffset.invoke(field)).longValue();
    }

    private static void putStaticViaUnsafe(Field field, Object value)
            throws ReflectiveOperationException {
        if (!initUnsafe()) {
            throw new IllegalStateException("Unsafe fallback unavailable");
        }
        if (!Modifier.isStatic(field.getModifiers())) {
            throw new IllegalArgumentException(field.getName() + " is not static");
        }

        Object base = field.getDeclaringClass();
        long offset = fieldOffset(field);
        Class<?> type = field.getType();

        if (!type.isPrimitive()) {
            sPutObject.invoke(sUnsafe, base, offset, value);
        } else if (type == int.class) {
            sPutInt.invoke(sUnsafe, base, offset, ((Number) value).intValue());
        } else if (type == long.class) {
            sPutLong.invoke(sUnsafe, base, offset, ((Number) value).longValue());
        } else if (type == boolean.class && sPutBoolean != null) {
            sPutBoolean.invoke(sUnsafe, base, offset, (Boolean) value);
        } else {
            throw new IllegalArgumentException("Unsupported static type " + type);
        }
    }

    /**
     * Writes a static field, falling back to Unsafe when ART refuses to set a
     * static final one (e.g. Build.PRODUCT, Build.VERSION.DEVICE_INITIAL_SDK_INT).
     * The write is read back so a silent no-op surfaces as an error.
     */
    private static void setStaticField(Field field, Object value) throws Exception {
        field.setAccessible(true);
        try {
            try {
                field.set(null, value);
            } catch (IllegalAccessException e) {
                putStaticViaUnsafe(field, value);
            }
            Object now = field.get(null);
            if (!Objects.equals(now, value)) {
                throw new IllegalStateException("write to " + field.getName()
                        + " did not stick (still " + now + ")");
            }
        } finally {
            field.setAccessible(false);
        }
    }

    private void spoofField(String fieldName, String value, String logSuffix) {
        if (value == null || value.isEmpty()) {
            return;
        }

        Field field = findBuildField(fieldName);
        if (field == null) {
            return;
        }

        field.setAccessible(true);
        try {
            String oldValue = String.valueOf(field.get(null));
            if (value.equals(oldValue)) {
                return;
            }

            Class<?> fieldType = field.getType();
            Object newValue;
            if (fieldType == String.class) {
                newValue = value;
            } else if (fieldType == int.class) {
                newValue = Integer.parseInt(value);
            } else if (fieldType == long.class) {
                newValue = Long.parseLong(value);
            } else if (fieldType == boolean.class) {
                newValue = Boolean.parseBoolean(value);
            } else {
                Log.w(TAG, "Unsupported field type: " + fieldType);
                return;
            }

            setStaticField(field, newValue);
            Log.d(TAG + "/Java:" + logSuffix, "[" + fieldName + "]: " + oldValue + " -> " + value);
        } catch (Exception e) {
            Log.e(TAG, "Failed to spoof " + fieldName, e);
        } finally {
            field.setAccessible(false);
        }
    }

    private static Field findBuildField(String fieldName) {
        for (Class<?> target : new Class<?>[] { Build.class, Build.VERSION.class }) {
            for (Field f : target.getDeclaredFields()) {
                if (f.getName().equals(fieldName)) {
                    return f;
                }
            }
        }
        return null;
    }

    public boolean isSpoofPropsEnabled() {
        ensureLoaded();
        return mConfigLoaded;
    }

    public boolean isSpoofBuildEnabled() {
        ensureLoaded();
        return mConfigLoaded;
    }

    public boolean isSpoofGmsEnabled() {
        return SettingsHelper.isSpoofGmsEnabled();
    }

    public boolean isSpoofVendingEnabled() {
        return SettingsHelper.isSpoofVendingEnabled();
    }

    public Map<String, String> getSystemProperties() {
        return mSystemProperties;
    }

    public void setCurrentProcess(String processName) {
        mCurrentProcess = processName;
    }

    public String getCurrentProcess() {
        if (mCurrentProcess != null) return mCurrentProcess;
        try {
            String processName = ActivityThread.currentProcessName();
            if (processName != null && !processName.isEmpty()) {
                mCurrentProcess = processName;
                return processName;
            }
        } catch (Throwable ignored) {
        }
        try {
            String processName = android.app.Application.getProcessName();
            if (processName != null && !processName.isEmpty()) {
                mCurrentProcess = processName;
                return processName;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public boolean isCurrentProcessDroidGuard() {
        return isDroidGuard(getCurrentProcess());
    }

    public boolean isCurrentProcessTarget() {
        String proc = getCurrentProcess();
        return isDroidGuard(proc) || isVending(proc);
    }

    /**
     * Installs native property overrides into the target process mappings (DroidGuard or
     * Vending), falling back to Java property overrides if native installation is unavailable.
     */
    public void spoofProps(String processName) {
        mCurrentProcess = processName;
        if (!isSpoofPropsEnabled()
                || (!isDroidGuard(processName) && !isVending(processName))
                || mSystemProperties.isEmpty()) {
            return;
        }
        try {
            String[] keys = mSystemProperties.keySet().toArray(new String[0]);
            String[] values = new String[keys.length];
            for (int i = 0; i < keys.length; i++) {
                values[i] = mSystemProperties.get(keys[i]);
            }
            if (!KaoriosPifInstaller.isInstalled()) {
                int result = KaoriosPifInstaller.installNativePif(keys, values);
                if (result <= 0) {
                    KaoriosPifInstaller.installPropertyOverrides(keys, values);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Resolves a spoofed property matching an exact key or single-{@code *} pattern
     * ({@code *suffix} or {@code prefix*suffix}), prioritizing the longest fixed match.
     */
    public String getSpoofedProperty(String key) {
        if (!isSpoofPropsEnabled() || key == null || key.isEmpty()) {
            return null;
        }

        String val = mSystemProperties.get(key);
        if (val != null) return val;

        String bestVal = null;
        int bestScore = -1;
        for (Map.Entry<String, String> entry : mSystemProperties.entrySet()) {
            String pattern = entry.getKey();
            if (pattern == null) continue;
            int star = pattern.indexOf('*');
            if (star < 0 || pattern.indexOf('*', star + 1) >= 0) continue;
            String prefix = pattern.substring(0, star);
            String suffix = pattern.substring(star + 1);
            if (prefix.isEmpty() && suffix.isEmpty()) continue;
            int score = prefix.length() + suffix.length();
            if (score > bestScore
                    && key.length() > score
                    && key.startsWith(prefix)
                    && key.endsWith(suffix)) {
                bestVal = entry.getValue();
                bestScore = score;
            }
        }
        if (bestVal != null) return bestVal;

        return KaoriosPifInstaller.getSpoofedProperty(key);
    }

    public Map<String, String> getBuildFields() {
        return mBuildFields;
    }

    public boolean isConfigLoaded() {
        return mConfigLoaded;
    }
}
