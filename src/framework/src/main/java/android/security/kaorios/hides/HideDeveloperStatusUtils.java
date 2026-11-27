package android.security.kaorios.hides;

import android.content.ContentResolver;
import android.provider.Settings;

import com.kousei.framework.KaoriosFramework;
import org.lsposed.lsparanoid.Obfuscate;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Hook phía framework: ẩn trạng thái Developer và spoof các cài đặt nhạy cảm khỏi các app cấu hình
 * trong {@link KaoriosFramework#KAORIOS_HIDE_DEV} (JSON object map, field {@code hidedev}).
 *
 * Đồng bộ với SettingsSpoofController của Evolution-X.
 *
 * <p>Mỗi lần {@link #shouldHideDevStatus(ContentResolver, String, String)} được gọi lần đầu trong
 * process, set sticky flag {@link KaoriosFramework#KAORIOS_HIDE_DEV_WORK} để app Kaorios Toolbox
 * biết hook đang chạy thật trên ROM này (mở tab "Tính năng ẩn"). Flag không tự reset về 0.
 */
@Obfuscate
public class HideDeveloperStatusUtils {

    public static final Map<String, String> SPOOFED_SETTINGS;
    static {
        Map<String, String> map = new HashMap<>();
        map.put("adb_enabled", "0");
        map.put("development_settings_enabled", "0");
        map.put("adb_wifi_enabled", "0");
        map.put("package_verifier_user_consent", "0");
        map.put("verify_apps_over_usb", "0");
        map.put("accessibility_enabled", "0");
        map.put("enabled_accessibility_services", "");
        map.put("accessibility_display_inversion_enabled", "0");
        SPOOFED_SETTINGS = Collections.unmodifiableMap(map);
    }

    public static boolean isDeveloperSetting(String name) {
        return name != null && SPOOFED_SETTINGS.containsKey(name);
    }

    public static String getSpoofedSettingValue(String name) {
        if (name == null) return null;
        return SPOOFED_SETTINGS.get(name);
    }

    private static final ThreadLocal<Boolean> sLookupGuard = new ThreadLocal<>();

    public static boolean isLookupInProgress() {
        return Boolean.TRUE.equals(sLookupGuard.get());
    }

    public static void setLookupInProgress(boolean inProgress) {
        if (inProgress) {
            sLookupGuard.set(Boolean.TRUE);
        } else {
            sLookupGuard.remove();
        }
    }

    private static volatile boolean sFlaggedOnce = false;

    /**
     * Set sticky flag {@link KaoriosFramework#KAORIOS_HIDE_DEV_WORK}=1 một lần duy nhất mỗi
     * process. Bọc try/catch boot-safe — lỗi ghi Settings sẽ không đánh dấu {@code sFlaggedOnce}
     * để lần sau có thể thử lại (nhưng không throw ra caller).
     */
    private static void markDevWorkingOnce(ContentResolver cr) {
        if (sFlaggedOnce || cr == null) return;
        synchronized (HideDeveloperStatusUtils.class) {
            if (sFlaggedOnce) return;
            try {
                sFlaggedOnce = Settings.Global.putString(
                        cr, KaoriosFramework.KAORIOS_HIDE_DEV_WORK, "1");
            } catch (Throwable ignored) {
                // Không đánh dấu để lần tiếp theo thử lại; có thể boot sớm chưa ghi được Settings.
            }
        }
    }

    /**
     * Package-visible test helper: reset flagged status.
     * @hide
     */
    public static void resetFlaggedOnceForTest() {
        sFlaggedOnce = false;
    }

    public static boolean shouldHideDevStatus(
            ContentResolver cr, String packageName, String name) {
        if (cr == null || packageName == null || name == null) {
            return false;
        }
        if (!isDeveloperSetting(name)
                || "android".equals(packageName)
                || "com.android.providers.settings".equals(packageName)) {
            return false;
        }
        if (isLookupInProgress()) {
            return false;
        }
        setLookupInProgress(true);
        try {
            markDevWorkingOnce(cr);
            return KaoriosFramework.getHideConfig(cr, packageName).hideDev;
        } catch (Throwable t) {
            return false;
        } finally {
            setLookupInProgress(false);
        }
    }
}
