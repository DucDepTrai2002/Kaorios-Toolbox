package android.security.kaorios;

/** Explicit opt-in diagnostic API. This class performs no library loading until initialize(). */
public final class PifNative {
    private static final String LIBRARY = "kaoripif_diagnostic";
    private static boolean loaded;
    private static PifNativeStatus status = new PifNativeStatus(PifNativeStatus.State.DISABLED, "not initialized");

    private PifNative() {}

    public static synchronized PifNativeStatus initialize() {
        if (status.isReady()) return status;
        try {
            if (!loaded) { System.loadLibrary(LIBRARY); loaded = true; }
            int apiVer = nativeApiVersion();
            if (apiVer != 1) {
                status = new PifNativeStatus(PifNativeStatus.State.VERSION_MISMATCH, "native API version mismatch: expected 1, got " + apiVer);
                return status;
            }
            String[] result = nativeInitialize();
            status = fromNative(result, PifNativeStatus.State.INITIALIZATION_FAILED);
        } catch (UnsatisfiedLinkError error) {
            String msg = error.getMessage();
            PifNativeStatus.State state = loaded ? PifNativeStatus.State.DEPENDENCY_MISSING : PifNativeStatus.State.MISSING_LIBRARY;
            if (msg != null && (msg.contains("unsupported") || msg.contains("wrong architecture") || msg.contains("ELF"))) {
                state = PifNativeStatus.State.UNSUPPORTED_ABI;
            }
            status = new PifNativeStatus(state, msg);
        } catch (LinkageError error) {
            status = new PifNativeStatus(PifNativeStatus.State.INITIALIZATION_FAILED, error.getMessage());
        } catch (SecurityException error) {
            status = new PifNativeStatus(PifNativeStatus.State.LOAD_FAILED, error.getMessage());
        } catch (RuntimeException error) {
            status = new PifNativeStatus(PifNativeStatus.State.INITIALIZATION_FAILED, error.getMessage());
        }
        return status;
    }

    public static synchronized PifNativeStatus replaceConfiguration(String[] keys, String[] values) {
        if (keys == null || values == null || keys.length != values.length) {
            return new PifNativeStatus(PifNativeStatus.State.INVALID_INPUT, "keys and values must have equal lengths",
                    status.getModuleVersion(), status.getApiVersion(), status.getAbi());
        }
        if (!status.isReady()) return status;
        try {
            PifNativeStatus result = fromNative(nativeReplace(keys, values), PifNativeStatus.State.INITIALIZATION_FAILED);
            if (result.getState() == PifNativeStatus.State.INVALID_INPUT) {
                return result;
            }
            status = result;
        } catch (RuntimeException | LinkageError error) {
            status = new PifNativeStatus(PifNativeStatus.State.INITIALIZATION_FAILED, error.getMessage(),
                    status.getModuleVersion(), status.getApiVersion(), status.getAbi());
        }
        return status;
    }

    public static synchronized String resolveConfiguredValue(String key) {
        if (!status.isReady() || key == null) return null;
        try { return nativeResolve(key); } catch (RuntimeException | LinkageError error) { return null; }
    }

    public static synchronized String readAndroidProperty(String key) {
        if (!status.isReady() || key == null) return null;
        try { return nativeReadAndroidProperty(key); } catch (RuntimeException | LinkageError error) { return null; }
    }

    public static synchronized PifNativeStatus getStatus() { return status; }
    public static synchronized boolean isAvailable() { return status.isReady(); }
    public static synchronized String getModuleVersion() { return status.getModuleVersion(); }
    public static synchronized int getApiVersion() { return status.getApiVersion(); }
    public static synchronized String getAbi() { return status.getAbi(); }

    private static PifNativeStatus fromNative(String[] result, PifNativeStatus.State failure) {
        if (result == null || result.length < 2) return new PifNativeStatus(failure, "invalid native status");
        String moduleVersion = result.length > 2 ? result[2] : "";
        int apiVer = 0;
        if (result.length > 3 && result[3] != null && !result[3].isEmpty()) {
            try { apiVer = Integer.parseInt(result[3]); } catch (NumberFormatException ignored) {}
        }
        String abi = result.length > 4 ? result[4] : "";
        try {
            return new PifNativeStatus(PifNativeStatus.State.valueOf(result[0]), result[1], moduleVersion, apiVer, abi);
        } catch (IllegalArgumentException error) {
            return new PifNativeStatus(failure, result[1], moduleVersion, apiVer, abi);
        }
    }

    private static native int nativeApiVersion();
    private static native String[] nativeInitialize();
    private static native String[] nativeReplace(String[] keys, String[] values);
    private static native String nativeResolve(String key);
    private static native String nativeReadAndroidProperty(String key);
}
