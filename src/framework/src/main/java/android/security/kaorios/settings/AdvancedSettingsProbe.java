package android.security.kaorios.settings;

/**
 * Read-only challenge for the two SettingsProvider hook stages. A response is
 * produced only when removal and value filtering saw the same fresh key on the
 * same provider thread. No Settings reads, writes or policy refreshes are needed.
 */
public final class AdvancedSettingsProbe {
    private static final String PREFIX = "kaorios_advanced_probe_";
    private static final String RESPONSE_PREFIX = "kaorios-advanced-v1:";
    private static final int NONCE_LENGTH = 32;
    private static final ThreadLocal<String> PENDING = new ThreadLocal<>();

    private AdvancedSettingsProbe() {}

    public static boolean isProbe(String namespace, String name) {
        if (!("global".equals(namespace) || "secure".equals(namespace)
                || "system".equals(namespace))
                || name == null || name.length() != PREFIX.length() + NONCE_LENGTH
                || !name.startsWith(PREFIX)) {
            return false;
        }
        for (int i = PREFIX.length(); i < name.length(); i++) {
            char c = name.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                return false;
            }
        }
        return true;
    }

    public static void onShouldRemoveSetting(String namespace, String name) {
        // Never retain an earlier probe when a new, invalid attempt is observed.
        PENDING.remove();
        if (isProbe(namespace, name)) {
            PENDING.set(namespace + ":" + name);
        }
    }

    /** Returns a one-shot response, or null if either hook stage is missing. */
    public static String filterSettingValue(String namespace, String name) {
        String pending = PENDING.get();
        PENDING.remove();
        if (!isProbe(namespace, name) || !((namespace + ":" + name).equals(pending))) {
            return null;
        }
        return RESPONSE_PREFIX + namespace + ":" + name.substring(PREFIX.length());
    }
}
