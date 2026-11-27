package android.security.kaorios;

import android.app.ActivityManager;
import android.app.ActivityThread;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads TrickyStore config straight from {@link Settings} and watches it live.
 *
 * <p>Kaorios writes its config to {@link Settings.Global} only, so every key is read from
 * {@link Settings.Global} — the single source of truth — and a {@link ContentObserver} is
 * registered on that namespace so changes take effect immediately. The
 * TrickyStore/PIF stack consumes these values through this class instead of the AMS binder path.
 *
 * @hide
 */
public final class SettingsHelper {
    private static final String TAG = "TrickyStoreSettings";

    public static final String KEY_TARGET = "kaorios_target_txt";
    public static final String KEY_KEYBOX = "kaorios_keybox_xml";
    public static final String KEY_PATCH = "kaorios_security_patch";
    // Công tắc "always strong": khi =1/true, mọi target AUTO đều được forge chuỗi hardware-backed
    // (verified+locked) mà KHÔNG dò TEE, nên Play Integrity luôn đủ điều kiện STRONG kể cả khi TEE
    // thật còn nguyên/không chắc chắn. Kaorios ghi vào Settings.Global.
    public static final String KEY_ALWAYS_STRONG = "kaorios_always_strong";
    public static final String KEY_PIF = "kaorios_pif_json";
    // GameProps spoof config (đọc one-shot bởi service của nó lúc init).
    public static final String KEY_GAMEPROPS = "kaorios_gameprops_json";
    public static final String KEY_HIDE_USB_CHARGING = "kaorios_hide_usb_charging";
    public static final String KEY_DISABLE_FLAG_SECURE = "kaorios_secure_flag";
    public static final String KEY_HIDE_APP_LIST_TARGETS = "kaorios_hide_app_list_targets";
    // HMA (Hide My Applications) — cấu hình JSON tương thích HMA-OSS (configVersion=1) cho
    // HmaPolicyEngine chạy trong system_server, + công tắc bật nhóm tính năng nâng cao.
    public static final String KEY_HMA_CONFIG = "kaorios_hma_config";
    public static final String KEY_ADVANCED_FEATURES = "kaorios_advanced_features";

    public static final String KEY_KEYBOX_ACTIVE_PROFILE = "kaorios_keybox_active_profile";
    public static final String KEY_KEYBOX_HW_XML = "kaorios_keybox_hw_xml";
    public static final String KEY_KEYBOX_RKP_XML = "kaorios_keybox_rkp_xml";
    public static final String KEY_KEYBOX_APPLY_ALL = "kaorios_keybox_apply_all";
    public static final String KEY_KEYBOX_APPLY_ALL_MODE = "kaorios_keybox_apply_all_mode";
    public static final String KEY_SPOOF_GMS = "kaorios_spoof_gms";
    public static final String KEY_SPOOF_VENDING = "kaorios_spoof_vending";
    public static final String KEY_FAKEGAPPS_SPOOF = "kaorios_fakegapps_spoof";
    public static final String KEY_SPOOF_GAMEPROPS =
            com.kousei.framework.KaoriosFramework.KAORIOS_SPOOF_GAMEPROPS;

    // Attestation transport. Global is canonical; Secure is read only as a legacy fallback
    // when the Global value is absent. Only these keys are dual-read — every other key stays
    // Global-only. The keybox profile keys (hw/rkp) have no Secure counterpart.
    public static final String SECURE_KEY_TARGET =
            com.kousei.framework.KaoriosFramework.SECURE_SPOOF_TRICKYSTORE_TARGET;
    public static final String SECURE_KEY_KEYBOX =
            com.kousei.framework.KaoriosFramework.SECURE_SPOOF_TRICKYSTORE_KEYBOX;
    public static final String SECURE_KEY_PATCH =
            com.kousei.framework.KaoriosFramework.SECURE_SPOOF_TRICKYSTORE_PATCH;
    public static final String SECURE_KEY_PIF =
            com.kousei.framework.KaoriosFramework.SECURE_SPOOF_PIF_CONFIG;

    // Công tắc debug TOÀN framework. Đặt (Secure/Global/System) kaorios_debug=1 để bật log chi tiết
    // ở mọi lớp mà không cần đặt DEBUG/VERBOSE_LOGS trong từng config.
    public static final String KEY_DEBUG = "kaorios_debug";

    private static final String[] KEYS = {
        KEY_TARGET, KEY_KEYBOX, KEY_PATCH, KEY_ALWAYS_STRONG,
        KEY_HMA_CONFIG, KEY_ADVANCED_FEATURES,
        KEY_KEYBOX_ACTIVE_PROFILE, KEY_KEYBOX_HW_XML, KEY_KEYBOX_RKP_XML,
        KEY_KEYBOX_APPLY_ALL, KEY_KEYBOX_APPLY_ALL_MODE,
        KEY_SPOOF_GMS, KEY_SPOOF_VENDING, KEY_SPOOF_GAMEPROPS,
        KEY_FAKEGAPPS_SPOOF,
    };

    // --- Công tắc debug toàn cục (đọc rẻ: cache 2s, hoạt động ở mọi tiến trình) --------------------
    private static volatile boolean sDebug;
    private static volatile long sDebugReadAt;

    /** true nếu debug đang bật (kaorios_debug=1/true). Đây là 1 hàm bật debug cho toàn framework. */
    public static boolean isDebug() {
        long now = SystemClock.uptimeMillis();
        if (now - sDebugReadAt > 2000L) {   // throttle: đọc Settings tối đa 2s/lần
            sDebugReadAt = now;
            String v = readStatic(KEY_DEBUG);
            sDebug = "1".equals(v) || "true".equalsIgnoreCase(v);
        }
        return sDebug;
    }

    /** Log.d chỉ khi debug bật — dùng chung cho mọi lớp framework. */
    public static void logd(String tag, String msg) {
        if (isDebug()) Log.d(tag, msg);
    }

    public static void logd(String tag, String msg, Throwable t) {
        if (isDebug()) Log.d(tag, msg, t);
    }

    /**
     * The real application {@link Context}, cached by {@link KaoriosHooks#initContext(Context)}
     * (the {@code Instrumentation.newApplication} hook). In many processes
     * {@link ActivityThread#currentApplication()} returns null when the framework needs to
     * read Settings, so this cached context is the primary source in {@link #getContext()}.
     */
    public static volatile Context sAppContext;

    /** The system_server-side instance created by {@link #initSystemServer()}. */
    private static volatile SettingsHelper sSystemServer;

    /** Prime privileged default settings on system_server initialization. */
    static boolean primeSystemSettings(ContentResolver cr) {
        if (cr == null) return false;
        String time = Settings.Global.getString(cr, com.kousei.framework.KaoriosFramework.KAORIOS_TIME);
        if (time == null || time.isEmpty()) {
            if (!Settings.Global.putString(cr, com.kousei.framework.KaoriosFramework.KAORIOS_TIME, "1")) {
                return false;
            }
        }
        Settings.Global.putString(cr, com.kousei.framework.KaoriosFramework.KAORIOS_SECURE_FLAG_WORK, "1");
        return true;
    }

    /**
     * system_server entry point. Injected at the very start of
     * {@code SystemServer.startOtherServices()} via smali:
     *
     * <pre>invoke-static {}, Landroid/security/kaorios/SettingsHelper;-&gt;initSystemServer()V</pre>
     *
     * Runs the once-per-boot privileged work off the boot thread: starts
     * an authoritative Settings watcher.
     */
    public static void initSystemServer() {
        if (sSystemServer != null) {
            return;
        }
        synchronized (SettingsHelper.class) {
            if (sSystemServer != null) {
                return;
            }
            sSystemServer = new SettingsHelper();
        }
        final SettingsHelper helper = sSystemServer;
        helper.mForceStop = true;   // chỉ system_server được phép force-stop
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Context sysCtx = getContext();
                    if (sysCtx != null) {
                        if (!primeSystemSettings(sysCtx.getContentResolver())) {
                            // AdvancedPolicyService uses KAORIOS_TIME as its generation
                            // token and treats a null token as READ_FAILURE, so a failed
                            // prime must not be assumed to have happened. It retries on
                            // its own schedule either way.
                            Log.w(TAG, "initSystemServer: KAORIOS_TIME not primed");
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "initSystemServer: prime system settings failed", t);
                }
                try {
                    Context sysCtx = getContext();
                    if (sysCtx != null) {
                        ReconciliationResult result = reconcileLegacySettings(sysCtx.getContentResolver());
                        if (!result.isSuccessful()) {
                            Log.w(TAG, "Settings reconciliation incomplete: " + result.failed + " failures");
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "initSystemServer: settings reconciliation failed");
                }
                try {
                    helper.setOnChangeListener(new OnChangeListener() {
                        @Override
                        public void onSettingsChanged() {
                            Log.i(TAG, "TrickyStore settings changed (system_server)");
                        }
                    });
                    helper.startObserving();
                } catch (Throwable t) {
                    Log.e(TAG, "initSystemServer: startObserving failed", t);
                }
            }
        }, "TrickyStoreInit");
        thread.start();
    }

    /** Notified (on a background thread) whenever any watched key changes. @hide */
    public interface OnChangeListener {
        void onSettingsChanged();
    }

    private volatile OnChangeListener mListener;
    private volatile boolean mObserving;

    /**
     * Chỉ instance system_server (tạo trong {@link #initSystemServer()}) mới bật cờ này. Khi bật,
     * observer còn theo dõi {@link #KEY_GAMEPROPS} và FORCE-STOP các gói bị ảnh hưởng ngay khi
     * Kaorios đổi cấu hình — vì GameProps/TrickyStore đọc cấu hình MỘT LẦN lúc tiến trình
     * khởi tạo, nên app đang chạy phải bị dừng để tiến trình mới nạp lại cấu hình.
     * Chỉ system_server có đủ quyền {@code FORCE_STOP_PACKAGES}; app Kaorios thì không.
     */
    private volatile boolean mForceStop;

    /** Không bao giờ force-stop những gói này (dừng "android" = sập hệ thống). */
    private static final List<String> FORCE_STOP_DENY =
            Arrays.asList("android", "com.kousei.kaorios");

    // Populated once we start observing; before that the getters read live each call.
    private volatile String mTarget;
    private volatile String mKeyBox;
    private volatile String mPatch;
    private volatile boolean mAlwaysStrong;
    private volatile boolean mFakeGappsSpoof;
    private volatile String mHmaConfig = "";
    private volatile boolean mAdvancedFeatures;
    private volatile String mKeyboxActiveProfile = "hw";
    private volatile String mKeyboxHwXml;
    private volatile String mKeyboxRkpXml;
    private volatile boolean mKeyboxApplyAll = true;
    private volatile String mKeyboxApplyAllMode = "gen";

    private HandlerThread mThread;
    private ContentObserver mObserver;

    public void setOnChangeListener(OnChangeListener listener) {
        mListener = listener;
    }

    /** true nếu đã bắt đầu observe (tức đã có Context). @hide */
    public boolean isObserving() {
        return mObserving;
    }

    public String getTrickyStoreTarget() {
        if (!mObserving) startObserving();
        String val = mObserving ? mTarget : readAcross(KEY_TARGET, null);
        if (val == null) {
            val = readAcross("target", null);
        }
        return val;
    }

    public String getTrickyStoreKeyBox() {
        if (!mObserving) startObserving();
        String activeProfile = getKeyboxActiveProfile();
        if ("rkp".equalsIgnoreCase(activeProfile)) {
            String rkp = mObserving ? mKeyboxRkpXml : readAcross(KEY_KEYBOX_RKP_XML, null);
            if (rkp != null && !rkp.trim().isEmpty()) {
                return rkp;
            }
            String hw = mObserving ? mKeyboxHwXml : readAcross(KEY_KEYBOX_HW_XML, null);
            if (hw != null && !hw.trim().isEmpty()) {
                return hw;
            }
        } else {
            String hw = mObserving ? mKeyboxHwXml : readAcross(KEY_KEYBOX_HW_XML, null);
            if (hw != null && !hw.trim().isEmpty()) {
                return hw;
            }
            String rkp = mObserving ? mKeyboxRkpXml : readAcross(KEY_KEYBOX_RKP_XML, null);
            if (rkp != null && !rkp.trim().isEmpty()) {
                return rkp;
            }
        }
        String val = mObserving ? mKeyBox : readAcross(KEY_KEYBOX, null);
        if (val == null) {
            val = readAcross("keybox", null);
        }
        return val;
    }

    public String getKeyboxActiveProfile() {
        if (!mObserving) startObserving();
        if (mObserving) {
            return mKeyboxActiveProfile != null ? mKeyboxActiveProfile : "hw";
        }
        String profile = readAcross(KEY_KEYBOX_ACTIVE_PROFILE, null);
        return (profile != null && "rkp".equalsIgnoreCase(profile.trim())) ? "rkp" : "hw";
    }

    public boolean isKeyboxApplyToAll() {
        if (!mObserving) startObserving();
        if (mObserving) {
            return mKeyboxApplyAll;
        }
        String applyAll = readAcross(KEY_KEYBOX_APPLY_ALL, null);
        return applyAll == null || "1".equals(applyAll) || "true".equalsIgnoreCase(applyAll);
    }

    public String getKeyboxApplyAllMode() {
        if (!mObserving) startObserving();
        if (mObserving) {
            return mKeyboxApplyAllMode != null ? mKeyboxApplyAllMode : "gen";
        }
        String applyMode = readAcross(KEY_KEYBOX_APPLY_ALL_MODE, null);
        if (applyMode != null) {
            String lower = applyMode.trim().toLowerCase(java.util.Locale.US);
            if ("leaf".equals(lower) || "gen".equals(lower) || "auto".equals(lower)) {
                return lower;
            }
        }
        return "gen";
    }

    public String getKeyboxHwXml() {
        if (!mObserving) startObserving();
        return mObserving ? mKeyboxHwXml : readAcross(KEY_KEYBOX_HW_XML, null);
    }

    public String getKeyboxRkpXml() {
        if (!mObserving) startObserving();
        return mObserving ? mKeyboxRkpXml : readAcross(KEY_KEYBOX_RKP_XML, null);
    }

    public String getTrickyStorePatch() {
        if (!mObserving) startObserving();
        String val = mObserving ? mPatch : readAcross(KEY_PATCH, null);
        if (val == null) {
            val = readAcross("patch", null);
        }
        return val;
    }

    /**
     * "always strong" toggle, read like the other config: cached khi đang observe (KHÔNG I/O), chỉ
     * đọc sống ở nhánh dự phòng chưa-observe. QUAN TRỌNG: không được đọc sống trên hot path — getter
     * này bị gọi từ refreshTargets() vốn nằm trên đường SystemProperties.get -> isTarget, nếu đọc
     * Settings (binder IPC tới SettingsProvider) từ trong hook prop lúc boot sẽ deadlock -> bootloop.
     */
    public boolean isAlwaysStrong() {
        if (!mObserving) startObserving();
        // Luôn trả giá trị cached (mặc định false cho tới lần reload đầu) — KHÔNG bao giờ đọc sống,
        // vì getter này nằm trên hot path của hook SystemProperties.get. false = tắt tính năng, an toàn.
        return mAlwaysStrong;
    }

    // One-shot reads for the PIF / GameProps spoof services. They load config once at
    // service init, so no observer/cache is needed — just read across the namespaces.
    public static String getPifConfig() {
        String val = readStatic(KEY_PIF);
        if (val == null) {
            val = readStatic("pif");
        }
        return val;
    }

    public static String getGamePropsConfig() {
        String val = readStatic(KEY_GAMEPROPS);
        if (val == null || val.isEmpty()) {
            val = readStatic("gameprops");
        }
        return val;
    }

    /** Per-target allowlists written by Kaorios. */
    public static String getHideAppListConfig() {
        return readStatic(KEY_HIDE_APP_LIST_TARGETS);
    }

    public static boolean isSpoofGmsEnabled() {
        if (isEnabled(KEY_FAKEGAPPS_SPOOF)) return false;
        String val = readStatic(KEY_SPOOF_GMS);
        if (val == null || val.isEmpty()) return true;
        return "1".equals(val) || "true".equalsIgnoreCase(val);
    }

    public static boolean isSpoofVendingEnabled() {
        if (isEnabled(KEY_FAKEGAPPS_SPOOF)) return false;
        String val = readStatic(KEY_SPOOF_VENDING);
        if (val == null || val.isEmpty()) return true;
        return "1".equals(val) || "true".equalsIgnoreCase(val);
    }

    public static boolean isSpoofGamePropsEnabled() {
        String val = readStatic(KEY_SPOOF_GAMEPROPS);
        if (val == null || val.isEmpty()) return true;
        return "1".equals(val) || "true".equalsIgnoreCase(val);
    }

    /** Reads a live boolean controller setting shared with Kaorios/Quick Settings. */
    public static boolean isEnabled(String key) {
        String value = readStatic(key);
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    private static String readStatic(String key) {
        Context context = getContext();
        if (context == null) {
            return null;
        }
        return readAcross(context.getContentResolver(), key);
    }

    /**
     * Begins watching all three namespaces. No-op if already observing; if no
     * {@link Context} is available yet, it stays in live-read mode and retries on the
     * next getter call.
     */
    public synchronized void startObserving() {
        if (mObserving) {
            return;
        }
        Context context = getContext();
        if (context == null) {
            Log.w(TAG, "No context yet, reading Settings live until observing starts");
            return;
        }
        final ContentResolver resolver = context.getContentResolver();

        mThread = new HandlerThread("TrickyStoreSettings");
        mThread.start();
        Handler handler = new Handler(mThread.getLooper());
        mObserver = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                reload(resolver);
                Log.i(TAG, "TrickyStore settings changed (" + uri + "), reloaded");
                if (mForceStop) {
                    // Dừng các gói bị ảnh hưởng để chúng khởi tạo lại và nạp cấu hình spoof mới.
                    try {
                        handleForceStop(resolver, uri);
                    } catch (Throwable t) {
                        Log.w(TAG, "handleForceStop failed", t);
                    }
                }
                OnChangeListener listener = mListener;
                if (listener != null) {
                    try {
                        listener.onSettingsChanged();
                    } catch (Throwable t) {
                        Log.e(TAG, "onSettingsChanged listener failed", t);
                    }
                }
            }
        };

        for (String key : KEYS) {
            register(resolver, Settings.Global.getUriFor(key));
        }
        // Attestation keys are dual-homed: Kaorios may write the Secure copy, so watch both.
        register(resolver, Settings.Secure.getUriFor(SECURE_KEY_TARGET));
        register(resolver, Settings.Secure.getUriFor(SECURE_KEY_KEYBOX));
        register(resolver, Settings.Secure.getUriFor(SECURE_KEY_PATCH));
        // system_server còn theo dõi PIF/GameProps để force-stop app đang chạy (KEYS chỉ dùng cho
        // TrickyStore, được cache; hai key này chỉ cần biết ĐÃ ĐỔI để restart gói liên quan).
        if (mForceStop) {
            register(resolver, Settings.Global.getUriFor(KEY_PIF));
            register(resolver, Settings.Global.getUriFor(KEY_GAMEPROPS));
            register(resolver, Settings.Secure.getUriFor(SECURE_KEY_PIF));
        }

        reload(resolver);
        mObserving = true;
        Log.i(TAG, "Observing Settings.Global for TrickyStore keys");
    }

    private void register(ContentResolver resolver, Uri uri) {
        try {
            resolver.registerContentObserver(uri, false, mObserver);
        } catch (Exception e) {
            Log.w(TAG, "Failed to observe " + uri, e);
        }
    }

    public void reload() {
        Context context = getContext();
        if (context != null) {
            reload(context.getContentResolver());
        }
    }

    void reload(ContentResolver resolver) {
        mTarget = readAcross(resolver, KEY_TARGET, null);
        if (mTarget == null) mTarget = readAcross(resolver, "target");
        mKeyBox = readAcross(resolver, KEY_KEYBOX, null);
        if (mKeyBox == null) mKeyBox = readAcross(resolver, "keybox");
        mPatch = readAcross(resolver, KEY_PATCH, null);
        if (mPatch == null) mPatch = readAcross(resolver, "patch");
        String strong = readAcross(resolver, KEY_ALWAYS_STRONG, null);
        mAlwaysStrong = "1".equals(strong) || "true".equalsIgnoreCase(strong);
        String hma = readAcross(resolver, KEY_HMA_CONFIG, null);
        mHmaConfig = hma != null ? hma : "";
        String adv = readAcross(resolver, KEY_ADVANCED_FEATURES, null);
        mAdvancedFeatures = "1".equals(adv) || "true".equalsIgnoreCase(adv);
        String fakeGapps = readAcross(resolver, KEY_FAKEGAPPS_SPOOF, null);
        mFakeGappsSpoof = "1".equals(fakeGapps) || "true".equalsIgnoreCase(fakeGapps);

        String profile = readAcross(resolver, KEY_KEYBOX_ACTIVE_PROFILE, null);
        mKeyboxActiveProfile = (profile != null && "rkp".equalsIgnoreCase(profile.trim())) ? "rkp" : "hw";
        mKeyboxHwXml = readAcross(resolver, KEY_KEYBOX_HW_XML, null);
        mKeyboxRkpXml = readAcross(resolver, KEY_KEYBOX_RKP_XML, null);

        String applyAll = readAcross(resolver, KEY_KEYBOX_APPLY_ALL, null);
        mKeyboxApplyAll = applyAll == null || "1".equals(applyAll) || "true".equalsIgnoreCase(applyAll);

        String applyMode = readAcross(resolver, KEY_KEYBOX_APPLY_ALL_MODE, null);
        if (applyMode != null) {
            String lower = applyMode.trim().toLowerCase(java.util.Locale.US);
            if ("leaf".equals(lower) || "gen".equals(lower) || "auto".equals(lower)) {
                mKeyboxApplyAllMode = lower;
            } else {
                mKeyboxApplyAllMode = "gen";
            }
        } else {
            mKeyboxApplyAllMode = "gen";
        }
    }

    /**
     * HMA config JSON (HMA-OSS format) — đọc từ CACHE của instance system_server, KHÔNG đọc sống.
     * HmaPolicyEngine gọi trên hot path của PM query nên phải rẻ (bài học bootloop: không I/O
     * Settings trên hot path). Rỗng cho tới khi observer nạp lần đầu → HMA coi như tắt (an toàn).
     */
    public static String getHmaConfig() {
        SettingsHelper s = sSystemServer;
        return s != null ? s.mHmaConfig : "";
    }

    /** Công tắc nhóm tính năng nâng cao (gate cho HMA). Đọc cache, không đọc sống. */
    public static boolean isAdvancedFeatures() {
        SettingsHelper s = sSystemServer;
        return s != null && s.mAdvancedFeatures;
    }

    /** Công tắc FakeGApps signature spoofing trong system_server. Đọc cache, không đọc sống. */
    public static boolean isFakeGappsSpoofEnabled() {
        SettingsHelper s = sSystemServer;
        return s != null && s.mFakeGappsSpoof;
    }

    private String readAcross(String key, String fallbackKey) {
        Context context = getContext();
        if (context == null) {
            return null;
        }
        return readAcross(context.getContentResolver(), key, fallbackKey);
    }

    static String readAcross(ContentResolver resolver, String key, String fallbackKey) {
        String val = readAcross(resolver, key);
        if (val == null && fallbackKey != null) {
            val = readAcross(resolver, fallbackKey);
        }
        return val;
    }

    /** Kaorios key -&gt; Evolution-X Secure key, for the attestation keys only. */
    private static String secureKeyFor(String key) {
        if (KEY_TARGET.equals(key)) return SECURE_KEY_TARGET;
        if (KEY_KEYBOX.equals(key)) return SECURE_KEY_KEYBOX;
        if (KEY_PATCH.equals(key)) return SECURE_KEY_PATCH;
        if (KEY_PIF.equals(key)) return SECURE_KEY_PIF;
        return null;
    }

    static String readAcross(ContentResolver resolver, String key) {
        String global = null;
        try {
            global = Settings.Global.getString(resolver, key);
        } catch (Throwable t) {
            // resolver or permission issue
        }

        String secureKey = secureKeyFor(key);
        if (secureKey == null || global != null) {
            return global;
        }
        return readSecure(resolver, secureKey);
    }

    static final class ReconciliationResult {
        final int migrated;
        final int mirrored;
        final int unchanged;
        final int failed;

        ReconciliationResult(int migrated, int mirrored, int unchanged, int failed) {
            this.migrated = migrated;
            this.mirrored = mirrored;
            this.unchanged = unchanged;
            this.failed = failed;
        }

        boolean isSuccessful() {
            return failed == 0;
        }
    }

    /** Reconciles fixed attestation mappings and verifies each explicit write. */
    static ReconciliationResult reconcileLegacySettings(ContentResolver resolver) {
        return reconcileSettings(resolver,
                new String[] {KEY_TARGET, KEY_KEYBOX, KEY_PATCH, KEY_PIF},
                new String[] {SECURE_KEY_TARGET, SECURE_KEY_KEYBOX, SECURE_KEY_PATCH, SECURE_KEY_PIF});
    }

    /** Package-private seam for opt-in instrumentation using isolated synthetic keys. */
    static ReconciliationResult reconcileSettings(
            ContentResolver resolver, String[] globalKeys, String[] secureKeys) {
        if (globalKeys == null || secureKeys == null || globalKeys.length != secureKeys.length) {
            return new ReconciliationResult(0, 0, 0, 1);
        }
        int migrated = 0;
        int mirrored = 0;
        int unchanged = 0;
        int failed = 0;
        for (int i = 0; i < globalKeys.length; i++) {
            String key = globalKeys[i];
            String secureKey = secureKeys[i];
            if (key == null || secureKey == null) {
                failed++;
                continue;
            }
            String global;
            String secure;
            try {
                global = Settings.Global.getString(resolver, key);
                secure = Settings.Secure.getString(resolver, secureKey);
            } catch (Throwable t) {
                failed++;
                continue;
            }
            if (global == null && secure == null) {
                unchanged++;
                continue;
            }
            boolean writeToGlobal = global == null;
            String desired = writeToGlobal ? secure : global;
            String current = writeToGlobal ? global : secure;
            if (desired == null || desired.equals(current)) {
                unchanged++;
                continue;
            }
            try {
                boolean wrote = writeToGlobal
                        ? Settings.Global.putString(resolver, key, desired)
                        : Settings.Secure.putString(resolver, secureKey, desired);
                String actual = writeToGlobal
                        ? Settings.Global.getString(resolver, key)
                        : Settings.Secure.getString(resolver, secureKey);
                if (!wrote || !desired.equals(actual)) {
                    failed++;
                } else if (writeToGlobal) {
                    migrated++;
                } else {
                    mirrored++;
                }
            } catch (Throwable t) {
                failed++;
            }
        }
        return new ReconciliationResult(migrated, mirrored, unchanged, failed);
    }

    private static String readSecure(ContentResolver resolver, String key) {
        try {
            return Settings.Secure.getString(resolver, key);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Context used for privileged settings work: the cached application context, or the
     * system context when running inside system_server where no application exists.
     */
    static Context getSystemContext() {
        return getContext();
    }

    private static Context getContext() {
        Context context = sAppContext;
        if (context != null) {
            return context;
        }
        context = ActivityThread.currentApplication();
        if (context != null) {
            return context;
        }
        try {
            ActivityThread thread = ActivityThread.currentActivityThread();
            if (thread != null) {
                return thread.getSystemContext();
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to obtain system context", t);
        }
        return null;
    }

    // --- Force-stop gói bị ảnh hưởng khi cấu hình spoof đổi (chỉ chạy ở system_server) ------------

    private static final String PKG_GMS = "com.google.android.gms";
    private static final String PKG_VENDING = "com.android.vending";

    /** Chọn gói cần dừng theo key vừa đổi rồi force-stop từng gói để nó nạp lại cấu hình spoof. */
    private void handleForceStop(ContentResolver resolver, Uri uri) {
        if (uri == null) return;
        Context ctx = getContext();
        if (ctx == null) return;
        String s = uri.toString();
        // Both namespaces feed the same config, so a Secure write has to force-stop the
        // same packages a Global write would.
        boolean targetChanged = s.endsWith("/" + KEY_TARGET) || s.endsWith("/" + SECURE_KEY_TARGET);
        boolean pifChanged = s.endsWith("/" + KEY_PIF) || s.endsWith("/" + SECURE_KEY_PIF);
        boolean keyboxChanged = s.endsWith("/" + KEY_KEYBOX) || s.endsWith("/" + SECURE_KEY_KEYBOX);
        boolean patchChanged = s.endsWith("/" + KEY_PATCH) || s.endsWith("/" + SECURE_KEY_PATCH);
        List<String> pkgs = new ArrayList<>();
        if (s.endsWith("/" + KEY_GAMEPROPS) || s.endsWith("/" + KEY_SPOOF_GAMEPROPS)) {
            // Spoof app & game → dừng đúng các gói được spoof.
            pkgs.addAll(packagesFromGameProps(getGamePropsConfig()));
        } else if (targetChanged) {
            // Apply TrickyStore → dừng các gói đích (GMS, vending, ...).
            pkgs.addAll(packagesFromTarget(getTrickyStoreTarget()));
        } else if (pifChanged) {
            // PIF đổi → dừng GMS và Vending.
            pkgs.add(PKG_GMS);
            pkgs.add(PKG_VENDING);
        } else if (keyboxChanged || patchChanged) {
            // Keybox/patch chỉ ảnh hưởng chứng thực keystore trong GMS.
            pkgs.add(PKG_GMS);
        }
        for (String pkg : pkgs) forceStop(ctx, pkg);
    }

    /** Gói từ blob TrickyStore target (JSON {@code [{"package":..}]} hoặc danh sách dòng text). */
    private static List<String> packagesFromTarget(String content) {
        List<String> out = new ArrayList<>();
        if (content == null || content.isEmpty()) return out;
        String trimmed = content.trim();
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            try {
                JSONArray arr = new JSONArray(trimmed);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String p = o.optString("package", "");
                    if (!p.isEmpty()) out.add(p);
                }
                return out;
            } catch (Throwable t) {
                Log.w(TAG, "parse target json failed", t);
            }
        }
        for (String raw : trimmed.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            while (line.endsWith("!") || line.endsWith("?") || line.endsWith("-")) {
                line = line.substring(0, line.length() - 1).trim();
            }
            if (!line.isEmpty()) {
                out.add(line);
            }
        }
        return out;
    }

    /** Gói từ blob GameProps {@code {"enabled":..,"games":{pkg:{...}}}}. */
    private static List<String> packagesFromGameProps(String json) {
        List<String> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONObject games = new JSONObject(json).optJSONObject("games");
            if (games != null) {
                java.util.Iterator<String> it = games.keys();
                while (it.hasNext()) {
                    String p = it.next();
                    if (p != null && !p.isEmpty()) out.add(p);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "parse gameprops failed", t);
        }
        return out;
    }

    static final int USER_ALL = -1;

    /** Force-stop 1 gói qua ActivityManager cho tất cả người dùng (UserHandle.USER_ALL = -1). */
    static void forceStop(Context ctx, String pkg) {
        forceStop(ctx, pkg, USER_ALL);
    }

    static void forceStop(Context ctx, String pkg, int userId) {
        if (pkg == null || pkg.isEmpty() || FORCE_STOP_DENY.contains(pkg)) return;
        boolean stoppedUser0Fallback = false;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                try {
                    Method m = ActivityManager.class.getMethod("forceStopPackageAsUser", String.class, int.class);
                    m.invoke(am, pkg, userId);
                    Log.i(TAG, "force-stopped(asUser) " + pkg + " user=" + userId + " to apply spoof");
                    return;
                } catch (NoSuchMethodException e) {
                    if (userId == 0 || userId == USER_ALL) {
                        Method m = ActivityManager.class.getMethod("forceStopPackage", String.class);
                        m.invoke(am, pkg);
                        stoppedUser0Fallback = true;
                        Log.i(TAG, "force-stopped " + pkg + " to apply spoof");
                        if (userId == 0) return;
                    }
                }
            }
        } catch (Throwable t) {
            // Tiếp tục fallback IActivityManager bên dưới
        }
        // Dự phòng: gọi thẳng IActivityManager.forceStopPackage(pkg, userId).
        try {
            Object iam = Class.forName("android.app.ActivityManager")
                    .getMethod("getService").invoke(null);
            if (iam != null) {
                try {
                    iam.getClass().getMethod("forceStopPackage", String.class, int.class)
                            .invoke(iam, pkg, userId);
                } catch (NoSuchMethodException e) {
                    iam.getClass().getMethod("forceStopPackageAsUser", String.class, int.class)
                            .invoke(iam, pkg, userId);
                }
                Log.i(TAG, "force-stopped(iam) " + pkg + " user=" + userId);
                return;
            }
        } catch (Throwable t2) {
            if (!stoppedUser0Fallback) {
                Log.w(TAG, "forceStop failed for " + pkg + " user=" + userId, t2);
            }
        }
    }
}
