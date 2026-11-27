package android.security.kaorios;

import android.app.ActivityThread;
import android.annotation.SuppressLint;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInfoList;
import android.content.pm.ResolveInfo;
import android.content.pm.ParceledListSlice;
import android.os.Binder;
import android.os.Process;
import android.provider.Settings;
import android.util.Log;
import android.security.KeyStore2;
import android.security.KeyStoreSecurityLevel;
import android.security.kaorios.hides.HideAppListUtils;
import android.security.kaorios.hides.HideDeveloperStatusUtils;
import android.security.kaorios.hides.HmaPolicyEngine;
import android.security.keystore.KeyGenParameterSpec;
import android.system.keystore2.Domain;
import android.system.keystore2.KeyDescriptor;
import android.system.keystore2.KeyEntryResponse;
import android.system.keystore2.KeyMetadata;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.HashSet;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Facade hook — gom mọi điểm hook về các static method smali-friendly, delegate sang các service
 * cùng package {@code android.security.kaorios} và stack attestation
 * {@code android.security.kaorios} (Evolution-X). Tất cả bọc try/catch: lỗi không bao giờ làm
 * hỏng app/keystore.
 *
 * Smali (chỉnh ref thành {@code Landroid/security/kaorios/KaoriosHooks;}):
 *   Instrumentation.newApplication(...)                 -> initContext(p1|p3)
 *   ApplicationPackageManager.hasSystemFeature          -> hasSystemFeature(p1,p2)  (Boolean, null=passthrough)
 *   AndroidKeyStoreKeyPairGeneratorSpi.generateKeyPair  -> initGenerateSoftwareKeyPair(p0) (KeyPair|null)
 *   AndroidKeyStoreSpi.engineGetCertificateChain        -> CertificateChainIfNeeded(p0, alias, vArr)
 *   SystemServer.startOtherServices                     -> initSystemServer()
 *   Intent.getIntExtra                                  -> filterIntentIntExtra(name,value)
 *   BaseParceledListSlice.getList                       -> filterPackageList(list)
 *
 * @hide
 */
public final class KaoriosHooks {
    private static final String TAG = "KaoriosHooks";
    private static final String MANAGER_PACKAGE = "com.kousei.kaorios";
    private static final ThreadLocal<Boolean> UID_LOOKUP_GUARD = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> HACK_GUARD = new ThreadLocal<>();

    private KaoriosHooks() {}

    /** Protocol handshake used by KaoriOS Manager to prove this framework payload is present. */
    public static int managerBridgeProtocol(Context context) {
        return context != null ? 1 : 0;
    }

    // Cử chỉ trợ lý — một ABI ổn định cho mọi điểm hook (MiuiSingleKeyRule, SystemUI gesture…).
    // Việc chọn đường theo phiên bản (ContextualSearchManager ở A14+, VIS ở A13) nằm trong
    // AssistTrigger, nên smali chỉ cần 1 invoke-static. Tất cả bọc try/catch, không bao giờ crash hook.

    /** Gọi Circle to Search (ContextualSearchManager nếu có, lùi về VIS trên A13). */
    public static boolean triggerCircleToSearch(int entryPoint) {
        return false;
    }

    /** Gọi Gemini (trợ lý đang hoạt động) — hoạt động từ Android 9 trở lên. */
    public static boolean triggerGemini() {
        return false;
    }

    /**
     * Điểm vào giữ nút Home (ví dụ chèn vào {@code MiuiSingleKeyRule.onLongPress} khi keyCode=3).
     * Trả true nếu đã kích hoạt trợ lý theo cờ của người dùng → hook nên {@code return-void}.
     */
    public static boolean onHomeLongPress() {
        return false;
    }

    /** Kèm theo {@code MiuiSingleKeyRule.supportLongPress}: true khi cử chỉ Home đang bật. */
    public static boolean supportHomeGesture() {
        return false;
    }

    /** Điểm vào vuốt/giữ thanh cử chỉ cạnh. Trả true nếu đã kích hoạt. */
    public static boolean onNaviGesture() {
        return false;
    }

    /** true khi cử chỉ cạnh/thanh điều hướng đang bật. */
    public static boolean supportNaviGesture() {
        return false;
    }

    /**
     * Điểm vào giữ nút nguồn → Gemini (ví dụ chèn vào PhoneWindowManager long-press power).
     * Trả true nếu đã gọi Gemini theo cờ người dùng → hook nên nuốt hành vi menu nguồn gốc.
     */
    public static boolean onPowerLongPress() {
        return false;
    }

    /** true khi cử chỉ giữ nút nguồn → Gemini đang bật. */
    public static boolean supportPowerGesture() {
        return false;
    }

    // 1) Instrumentation.newApplication -> spoof Build/props ----------------------------------------
    public static void initContext(Context context) {
        // Cache the real app context so SettingsHelper can read Settings in processes where
        // ActivityThread.currentApplication() is null. Never clobber a good context with null.
        if (context != null) {
            SettingsHelper.sAppContext = context;
        }
        String pkg = null;
        try {
            pkg = (context != null) ? context.getPackageName() : null;
        } catch (Throwable t) {
            SettingsHelper.logd(TAG, "getPackageName failed", t);
        }
        SettingsHelper.logd(TAG, "initContext pkg=" + pkg);

        try {
            GamePropsSpoofService gp = GamePropsSpoofService.getInstance();
            gp.loadConfig();   // đọc lại bằng context vừa cache (getInstance có thể đã chạy sớm khi context null)
            boolean en = gp.isEnabled();
            SettingsHelper.logd(TAG, "gameprops enabled=" + en + " pkg=" + pkg);
            if (en && pkg != null) {
                gp.spoofForPackage(pkg);
            }
            gp.applyPerAppSpoofFromContext(context);
        } catch (Throwable t) {
            SettingsHelper.logd(TAG, "gameprops error", t);
        }

        // PIF: spoof Build/props theo kaorios_pif_json (Global canonical, Secure fallback).
        try {
            PlayIntegritySpoofService pif = PlayIntegritySpoofService.getInstance();
            pif.loadConfig();   // thử lại sau khi đã cache context (lần đầu có thể chạy khi chưa có)
            String processName = null;
            try {
                // Instrumentation.newApplication runs before mInitialApplication is set.
                // getProcessName is static and already available from ActivityThread;
                // guarding it with currentApplication() misidentifies GMS's :unstable
                // process as the base package and silently skips every PIF Build field.
                processName = Application.getProcessName();
            } catch (Throwable ignored) {
            }
            if (processName == null) processName = pkg;
            SettingsHelper.logd(TAG, "PIF process=" + processName);
            pif.apply(processName);
        } catch (Throwable t) {
            SettingsHelper.logd(TAG, "pif error", t);
        }
    }

    // 2) ApplicationPackageManager.hasSystemFeature -> ẩn feature chứng thực phần cứng --------------
    // Với gói TARGET của TrickyStore, ẩn các feature chứng thực phần cứng để app KHÔNG yêu cầu
    // StrongBox / ATTEST_KEY / device-ID attestation — những đường mà forge mức-TEE của ta không
    // khớp được và bị detector dò riêng. null = passthrough.
    public static Boolean hasSystemFeature(String name, int version) {
        try {
            if (name != null) {
                switch (name) {
                    case "android.hardware.strongbox_keystore":
                    case "android.hardware.keystore.app_attest_key":
                    case "android.software.device_id_attestation":
                        if (TrickyStoreService.getInstance().isTarget(selfPackage())) {
                            return Boolean.FALSE;
                        }
                        break;
                    default:
                        break;
                }
            }
        } catch (Throwable t) {
        }
        return null;
    }

    // 3) AndroidKeyStoreKeyPairGeneratorSpi.generateKeyPair -> GENERATE (TEE hỏng) ------------------
    // Nhận chính SPI (p0). Nếu cần GENERATE: sinh keypair phần mềm, forge chuỗi từ keybox, import
    // key + chuỗi vào keystore rồi trả KeyPair hoàn chỉnh. null = passthrough (keystore thật xử lý).
    public static KeyPair initGenerateSoftwareKeyPair(Object spi) {
        try {
            if (spi == null) return null;
            Object ksObj = getFieldValue(spi, "mKeyStore");
            Object specObj = getFieldValue(spi, "mSpec");
            if (!(ksObj instanceof KeyStore2) || !(specObj instanceof KeyGenParameterSpec)) {
                return null;
            }

            String alias = (String) getFieldValue(spi, "mEntryAlias");
            if (isInternalAttestationAlias(alias)) return null;

            android.content.pm.IPackageManager pm = ActivityThread.getPackageManager();
            if (pm == null) return null;
            int callingUid = Binder.getCallingUid();
            String[] packages = pm.getPackagesForUid(callingUid);

            if (!TrickyStoreService.getInstance().needGenerate(callingUid, packages)) return null;

            KeyStore2 keyStore = (KeyStore2) ksObj;
            KeyGenParameterSpec spec = (KeyGenParameterSpec) specObj;

            int securityLevelIndex = spec.isStrongBoxBacked() ? 2 : 1;
            KeyStoreSecurityLevel securityLevel = keyStore.getSecurityLevel(securityLevelIndex);

            KeyDescriptor descriptor = new KeyDescriptor();
            descriptor.alias = alias;
            Object nsObj = getFieldValue(spi, "mEntryNamespace");
            int entryNamespace = (nsObj instanceof Number) ? ((Number) nsObj).intValue() : -1;
            descriptor.domain = (entryNamespace == -1) ? 0 : 2;
            descriptor.nspace = entryNamespace;
            descriptor.blob = null;

            return initGenerateKeyPair(spi, keyStore, securityLevel, descriptor, packages, callingUid);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Phần thân GENERATE: dựng tham số từ SPI, sinh key phần mềm, import + gắn chuỗi forge. */
    @SuppressLint("BlockedPrivateApi")
    private static KeyPair initGenerateKeyPair(Object spi, KeyStore2 keyStore,
            KeyStoreSecurityLevel securityLevel, KeyDescriptor descriptor,
            String[] packages, int callingUid) {
        try {
            // AOSP có thể refactor SPI fields giữa các bản Android — đọc an toàn, thiếu thì
            // dùng mặc định hợp lệ thay vì để NPE làm rớt cả luồng generate.
            int keySize = getIntField(spi, "mKeySizeBits", 256);
            int algorithm = getIntField(spi, "mKeymasterAlgorithm", 3);
            KeyGenParameterSpec spec = (KeyGenParameterSpec) getFieldValue(spi, "mSpec");

            CertificateGenerator.KeyGenParameters params =
                    new CertificateGenerator.KeyGenParameters();
            params.packages = packages != null ? packages.clone() : null;
            params.keySize = keySize;
            params.algorithm = algorithm;
            params.certificateSubject = spec.getCertificateSubject();
            params.certificateSerial = spec.getCertificateSerialNumber();
            params.certificateNotBefore = spec.getCertificateNotBefore();
            params.certificateNotAfter = spec.getCertificateNotAfter();

            Object rsaExpObj = getFieldValue(spi, "mRSAPublicExponent");
            if (rsaExpObj instanceof Number) {
                params.rsaPublicExponent = BigInteger.valueOf(((Number) rsaExpObj).longValue());
            } else if (rsaExpObj instanceof BigInteger) {
                params.rsaPublicExponent = (BigInteger) rsaExpObj;
            }

            Object ecCurveObj = getFieldValue(spi, "mEcCurveName");
            if (ecCurveObj instanceof String) {
                params.ecCurveName = (String) ecCurveObj;
            } else if (ecCurveObj instanceof Number) {
                params.ecCurve = ((Number) ecCurveObj).intValue();
            } else {
                params.ecCurve = 1;   // mặc định P-256
            }

            params.attestationChallenge = spec.getAttestationChallenge();
            if (params.attestationChallenge != null && params.attestationChallenge.length > 128) {
                return null;   // TEE thật cũng từ chối challenge quá dài
            }

            Object purposesObj = getFieldValue(spi, "mKeymasterPurposes");
            if (purposesObj instanceof int[]) {
                for (int p : (int[]) purposesObj) params.purpose.add(p);
            }
            Object digestsObj = getFieldValue(spi, "mKeymasterDigests");
            if (digestsObj instanceof int[]) {
                for (int d : (int[]) digestsObj) params.digest.add(d);
            }

            // Padding theo đúng request của app: tag chỉ xuất hiện trong attestation khi
            // thực sự được yêu cầu.
            try {
                for (String p : spec.getEncryptionPaddings()) {
                    Integer v = paddingValueFor(p, false);
                    if (v != null && !params.padding.contains(v)) params.padding.add(v);
                }
                for (String p : spec.getSignaturePaddings()) {
                    Integer v = paddingValueFor(p, true);
                    if (v != null && !params.padding.contains(v)) params.padding.add(v);
                }
            } catch (Throwable ignored) {
            }

            // RSA + OAEP: KeyMint 3+ báo MGF1 digests (RSA_OAEP_MGF_DIGEST), không phải digest
            // chính. Đọc thẳng field SPI (EvoX: mKeymasterMgf1Digests).
            Object mgf1Obj = getFieldValue(spi, "mKeymasterMgf1Digests");
            if (algorithm == 1 && mgf1Obj instanceof int[]) {
                Object padObj = getFieldValue(spi, "mKeymasterEncryptionPaddings");
                int[] paddings = (padObj instanceof int[]) ? (int[]) padObj : null;
                if (paddings != null) {
                    for (int padding : paddings) {
                        if (padding == 2 /* KM_PAD_RSA_OAEP */) {
                            for (int d : (int[]) mgf1Obj) {
                                if (!params.rsaOaepMgfDigest.contains(d)) {
                                    params.rsaOaepMgfDigest.add(d);
                                }
                            }
                            break;
                        }
                    }
                }
            }

            if (spec.isDevicePropertiesAttestationIncluded()) {
                params.brand = attestationProp("ro.product.brand_for_attestation", android.os.Build.BRAND);
                params.device = attestationProp("ro.product.device_for_attestation", android.os.Build.DEVICE);
                params.product = attestationProp("ro.product.name_for_attestation", android.os.Build.PRODUCT);
                params.manufacturer = attestationProp("ro.product.manufacturer_for_attestation", android.os.Build.MANUFACTURER);
                params.model = attestationProp("ro.product.model_for_attestation", android.os.Build.MODEL);
            }

            KeyPair kp = CertificateGenerator.generateKeyPair(params);
            if (kp == null) {
                throw new java.security.ProviderException("Failed to generate software key");
            }

            // KeyMint attestation tier trong cert extension: 1 = TEE, 2 = StrongBox.
            int securityLevelInt = spec.isStrongBoxBacked() ? 2 : 1;

            List<Certificate> chain =
                    CertificateGenerator.generateCertificateChain(
                            kp, params, securityLevelInt, callingUid);
            if (chain == null || chain.isEmpty()) {
                Log.w(TAG, "generateCertificateChain returned empty chain in GEN mode; falling back to hardware");
                return null;   // fallback sang đường hardware
            }

            byte[] keyBytes = kp.getPrivate().getEncoded();

            // Tham số import y hệt EvoX: dùng constructKeyImportArguments() của chính SPI
            // (đầy đủ KEY_SIZE/ALGORITHM/EC_CURVE/PURPOSE/BLOCK_MODE/PADDING/DIGEST/user-auth/
            // NO_AUTH_REQUIRED). Lùi về constructKeyGenerationArguments() cho fork cũ.
            Method constructArgsMethod = null;
            Class<?> clazz = spi.getClass();
            while (clazz != null) {
                try {
                    constructArgsMethod = clazz.getDeclaredMethod("constructKeyImportArguments");
                    break;
                } catch (NoSuchMethodException e) {
                    try {
                        constructArgsMethod = clazz.getDeclaredMethod("constructKeyGenerationArguments");
                        break;
                    } catch (NoSuchMethodException e2) {
                        clazz = clazz.getSuperclass();
                    }
                }
            }
            if (constructArgsMethod == null) return null;
            constructArgsMethod.setAccessible(true);
            Collection<?> importArgsRaw = (Collection<?>) constructArgsMethod.invoke(spi);

            List<android.hardware.security.keymint.KeyParameter> importArgs = new ArrayList<>();
            for (Object argObj : importArgsRaw) {
                android.hardware.security.keymint.KeyParameter arg =
                        (android.hardware.security.keymint.KeyParameter) argObj;
                int tag = arg.tag;
                // KeyMint importKey cấm các tag attestation và certificate tags (tránh lỗi -38 INVALID_ARGUMENT).
                if (tag == android.hardware.security.keymint.Tag.ATTESTATION_CHALLENGE
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_APPLICATION_ID
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_BRAND
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_DEVICE
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_PRODUCT
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_SERIAL
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_IMEI
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_MEID
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_MANUFACTURER
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_MODEL
                        || tag == android.hardware.security.keymint.Tag.ATTESTATION_ID_SECOND_IMEI
                        || tag == android.hardware.security.keymint.Tag.CERTIFICATE_SERIAL
                        || tag == android.hardware.security.keymint.Tag.CERTIFICATE_SUBJECT
                        || tag == android.hardware.security.keymint.Tag.CERTIFICATE_NOT_BEFORE
                        || tag == android.hardware.security.keymint.Tag.CERTIFICATE_NOT_AFTER
                        || tag == android.hardware.security.keymint.Tag.INCLUDE_UNIQUE_ID
                        || tag == android.hardware.security.keymint.Tag.RESET_SINCE_ID_ROTATION
                        || tag == android.hardware.security.keymint.Tag.DEVICE_UNIQUE_ATTESTATION) {
                    continue;
                }
                importArgs.add(arg);
            }

            // EvoX: KEY_FLAG_AUTH_BOUND_WITHOUT_CRYPTOGRAPHIC_LSKF_BINDING khi key quan trọng
            // với mã hoá thiết bị (bit 2). importKey(descriptor, null, args, flags, keyBytes).
            int flags = spec.isCriticalToDeviceEncryption() ? 4 : 0;
            KeyMetadata metadata = securityLevel.importKey(descriptor, null, importArgs, flags, keyBytes);

            byte[] userCert = null;
            byte[] chainBytes = null;
            userCert = chain.get(0).getEncoded();
            if (chain.size() > 1) {
                chainBytes = encodeCertificateChain(chain.subList(1, chain.size()));
            }
            keyStore.updateSubcomponents(descriptor, userCert, chainBytes);

            android.security.keystore2.AndroidKeyStorePublicKey publicKey;
            try {
                Method makeMethod = android.security.keystore2.AndroidKeyStoreProvider.class
                        .getDeclaredMethod("makeAndroidKeyStorePublicKeyFromKeyEntryResponse",
                                KeyDescriptor.class, KeyMetadata.class,
                                KeyStoreSecurityLevel.class, int.class);
                makeMethod.setAccessible(true);
                publicKey = (android.security.keystore2.AndroidKeyStorePublicKey) makeMethod
                        .invoke(null, descriptor, metadata, securityLevel, algorithm);
            } catch (Exception e) {
                Log.e(TAG, "makeAndroidKeyStorePublicKeyFromKeyEntryResponse failed", e);
                return null;
            }

            java.security.PrivateKey privateKey;
            try {
                Method getPrivKeyMethod = publicKey.getClass().getDeclaredMethod("getPrivateKey");
                getPrivKeyMethod.setAccessible(true);
                privateKey = (java.security.PrivateKey) getPrivKeyMethod.invoke(publicKey);
            } catch (Exception e) {
                Log.e(TAG, "getPrivateKey reflection failed", e);
                return null;
            }

            return new KeyPair(publicKey, privateKey);
        } catch (Throwable t) {
            Log.e(TAG, "initGenerateKeyPair failed in GEN mode; falling back to hardware", t);
            return null;
        }
    }

    // 4) AndroidKeyStoreSpi.engineGetCertificateChain -> LEAF_HACK -----------------------------------
    public static Certificate[] CertificateChainIfNeeded(Certificate[] chain) {
        if (chain == null || chain.length == 0) return chain;
        if (Boolean.TRUE.equals(HACK_GUARD.get())) return chain;   // chống đệ quy từ trong hack
        HACK_GUARD.set(Boolean.TRUE);
        try {
            int callingUid = Binder.getCallingUid();
            String[] packages = ActivityThread.getPackageManager().getPackagesForUid(callingUid);
            TrickyStoreService service = TrickyStoreService.getInstance();
            if (service.hasKeyboxes() && service.needHack(callingUid, packages)) {
                Certificate[] hacked = CertificateHacker.hackCertificateChain(chain, packages);
                if (hacked != null) return hacked;
            }
        } catch (Throwable t) {
        } finally {
            HACK_GUARD.remove();
        }

        return chain;
    }

    /**
     * SELF-domain variant for AndroidKeyStoreSpi.engineGetCertificateChain.
     *
     * <p>Besides rewriting the Java result, this stores the exact same leaf/CA bytes in the
     * Keystore2 entry. A later grant resolves to that entry, so owner KeyStore, grant KeyStore and
     * direct Binder readers all observe one chain without instrumenting getKeyEntry.</p>
     *
     * <p>Hook with {@code p0} (the SPI), {@code p1} (alias), and the chain about to be returned.
     * The old one-argument method remains available for integrations that do not need persistence.
     * Writes are deliberately limited to {@link Domain#APP}; grant and SELinux descriptors are
     * read-only here.</p>
     */
    public static Certificate[] CertificateChainIfNeeded(
            Object spi, String alias, Certificate[] chain) {
        if (isInternalAttestationAlias(alias)) return chain;
        Certificate[] rewritten = CertificateChainIfNeeded(chain);
        if (rewritten == null || rewritten == chain || rewritten.length == 0
                || alias == null || alias.isEmpty()) {
            return rewritten;
        }
        try {
            // KeyProperties.NAMESPACE_APPLICATION is hidden/missing on some vendor SDK stubs;
            // KeyMint defines the application namespace as -1.
            final int namespaceApplication = -1;
            int namespace = readIntField(spi, "mNamespace", namespaceApplication);
            if (namespace != namespaceApplication) {
                return rewritten;
            }

            KeyDescriptor descriptor = new KeyDescriptor();
            descriptor.domain = Domain.APP;
            descriptor.nspace = namespace; // ignored by Keystore2 for APP domain
            descriptor.alias = alias;
            descriptor.blob = null;

            byte[] leaf = rewritten[0].getEncoded();
            ByteArrayOutputStream caChain = new ByteArrayOutputStream();
            for (int i = 1; i < rewritten.length; i++) {
                caChain.write(rewritten[i].getEncoded());
            }

            // updateSubcomponents mutates the owner entry. Grants reference that same entry/key-id,
            // therefore their metadata immediately exposes these bytes as well.
            KeyStore2.getInstance().updateSubcomponents(descriptor, leaf, caChain.toByteArray());
            SettingsHelper.logd(TAG, "persisted SELF chain alias=" + alias
                    + " length=" + rewritten.length);
        } catch (Throwable t) {
            // Keep the already-rewritten Java result if persistence is unavailable on a vendor fork.
            SettingsHelper.logd(TAG, "persist SELF chain failed alias=" + alias, t);
        }
        return rewritten;
    }

    /** Rewrites binder certificate metadata so direct getKeyEntry and Java KeyStore agree. */
    public static KeyEntryResponse keyEntryResponseIfNeeded(KeyEntryResponse response) {
        try {
            if (response == null || response.metadata == null
                    || response.metadata.certificate == null) {
                return response;
            }

            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            List<Certificate> certificates = new ArrayList<>();
            certificates.add(factory.generateCertificate(
                    new ByteArrayInputStream(response.metadata.certificate)));
            byte[] caBytes = response.metadata.certificateChain;
            if (caBytes != null && caBytes.length > 0) {
                Collection<? extends Certificate> caCertificates = factory.generateCertificates(
                        new ByteArrayInputStream(caBytes));
                certificates.addAll(caCertificates);
            }

            Certificate[] original = certificates.toArray(new Certificate[0]);
            Certificate[] rewritten = CertificateChainIfNeeded(original);
            if (rewritten == null || rewritten == original || rewritten.length == 0) {
                return response;
            }

            response.metadata.certificate = rewritten[0].getEncoded();
            ByteArrayOutputStream encodedChain = new ByteArrayOutputStream();
            for (int i = 1; i < rewritten.length; i++) {
                encodedChain.write(rewritten[i].getEncoded());
            }
            response.metadata.certificateChain = encodedChain.toByteArray();
        } catch (Throwable ignore) {
        }
        return response;
    }

    /** Keeps the generateKey Binder result and the persisted entry on the same forged chain. */
    public static KeyMetadata keyMetadataIfNeeded(
            KeyDescriptor descriptor, KeyMetadata metadata) {
        if (metadata == null) return null;
        try {
            byte[] originalLeaf = metadata.certificate;
            byte[] originalChain = metadata.certificateChain;
            KeyEntryResponse wrapper = new KeyEntryResponse();
            wrapper.metadata = metadata;
            keyEntryResponseIfNeeded(wrapper);
            metadata = wrapper.metadata;
            boolean changed = metadata != null
                    && (metadata.certificate != originalLeaf
                    || metadata.certificateChain != originalChain);
            if (changed && descriptor != null && descriptor.domain == Domain.APP
                    && metadata != null && metadata.certificate != null) {
                KeyStore2.getInstance().updateSubcomponents(
                        descriptor, metadata.certificate, metadata.certificateChain);
            }
        } catch (Throwable t) {
            SettingsHelper.logd(TAG, "align generateKey metadata failed", t);
        }
        return metadata;
    }

    // 5) SystemServer.startOtherServices -> prime bootHash + observe Settings -----------------------
    public static void initSystemServer() {
        try {
            SettingsHelper.initSystemServer();
        } catch (Throwable ignore) {
        }
    }

    // KaoriOS Manager writes this live switch to Settings.Global. The services.jar hooks
    // call this small stable ABI instead of duplicating Settings access in every target.
    public static boolean isSecureFlag() {
        try {
            Context context = ActivityThread.currentApplication();
            if (context == null) {
                ActivityThread thread = ActivityThread.currentActivityThread();
                if (thread != null) {
                    context = thread.getSystemContext();
                }
            }
            return context != null && Settings.Global.getInt(
                    context.getContentResolver(),
                    SettingsHelper.KEY_DISABLE_FLAG_SECURE,
                    0) != 0;
        } catch (Throwable ignore) {
            return false;
        }
    }

    // 6) Intent.getIntExtra -> ẩn riêng trạng thái cắm nguồn USB khỏi ứng dụng ---------------------
    // ACTION_BATTERY_CHANGED dùng extra "plugged" với giá trị 2 cho BATTERY_PLUGGED_USB.
    // Khi người dùng bật công tắc, chỉ giá trị USB được đổi thành 0 (unplugged); AC/wireless giữ nguyên.
    public static int filterIntentIntExtra(String name, int value) {
        try {
            if ("plugged".equals(name)
                    && value == 2
                    && SettingsHelper.isEnabled(SettingsHelper.KEY_HIDE_USB_CHARGING)) {
                return 0;
            }
        } catch (Throwable ignore) {
        }
        return value;
    }

    /**
     * Filters package query lists inside a configured target process. Each target owns an
     * independent allowlist. Its own package, KaoriOS Manager and system packages always remain visible
     * so package-dependent Android components keep working.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List filterPackageList(List source) {
        // SettingsProvider may not be installed yet inside system_server.
        if (android.os.Process.myUid() % 100000 < 10000) return source;
        try {
            if (source == null || source.isEmpty()) return source;
            Context context = SettingsHelper.sAppContext;
            if (context == null) context = ActivityThread.currentApplication();
            String caller = context != null ? context.getPackageName() : ActivityThread.currentPackageName();
            if (context == null) {
                ActivityThread thread = ActivityThread.currentActivityThread();
                if (thread != null) context = thread.getSystemContext();
            }
            if (context == null) return source;
            String raw = SettingsHelper.getHideAppListConfig();
            if (caller == null || raw == null || raw.isEmpty()) return source;

            JSONObject rules = new JSONObject(raw).optJSONObject("rules");
            JSONObject rule = rules != null ? rules.optJSONObject(caller) : null;
            if (rule == null) return source;
            JSONArray packages = rule.optJSONArray("packages");
            if (packages == null) return source;
            HashSet<String> configured = new HashSet<>();
            for (int i = 0; i < packages.length(); i++) {
                String packageName = packages.optString(i, null);
                if (packageName != null && !packageName.isEmpty()) configured.add(packageName);
            }

            ArrayList filtered = new ArrayList(source.size());
            boolean customRomHide = context != null
                    && HideAppListUtils.isCustomRomHideEnabled(context.getContentResolver());
            for (Object item : source) {
                String packageName = packageNameOf(item);
                boolean isCustomRomHidden = customRomHide
                        && HideAppListUtils.isHiddenPackage(packageName);
                boolean keep = packageName == null || caller.equals(packageName)
                        || MANAGER_PACKAGE.equals(packageName)
                        || (!configured.contains(packageName) && !isCustomRomHidden);
                if (keep) {
                    filtered.add(item);
                }
            }
            SettingsHelper.logd(TAG, "hide applist caller=" + caller + " "
                    + source.size() + "->" + filtered.size());
            return filtered;
        } catch (Throwable t) {
            SettingsHelper.logd(TAG, "hide applist failed", t);
            return source;
        }
    }

    /**
     * Handles direct PackageManager probes such as getPackageInfo/getApplicationInfo.
     * Returning true makes ApplicationPackageManager report NameNotFoundException, matching
     * the observable state of a package that is not installed for the configured caller.
     */
    public static boolean shouldHidePackage(String packageName) {
        try {
            if (packageName == null || packageName.isEmpty()) return false;
            Context context = SettingsHelper.sAppContext;
            if (context == null) context = ActivityThread.currentApplication();
            if (context == null) {
                ActivityThread thread = ActivityThread.currentActivityThread();
                if (thread != null) context = thread.getSystemContext();
            }
            if (context == null) return false;
            String caller = ActivityThread.currentPackageName();
            if (caller == null || caller.isEmpty() || "android".equals(caller)) caller = context.getPackageName();
            if (caller == null || caller.equals(packageName) || MANAGER_PACKAGE.equals(packageName)) {
                return false;
            }
            if (HideAppListUtils.isCustomRomHideEnabled(context.getContentResolver())
                    && HideAppListUtils.isHiddenPackage(packageName)) {
                return true;
            }
            String raw = SettingsHelper.getHideAppListConfig();
            if (raw == null || raw.isEmpty()) return false;
            JSONObject rules = new JSONObject(raw).optJSONObject("rules");
            JSONObject rule = rules != null ? rules.optJSONObject(caller) : null;
            if (rule == null) return false;
            JSONArray packages = rule.optJSONArray("packages");
            if (packages == null) return false;
            boolean configured = false;
            for (int i = 0; i < packages.length(); i++) {
                if (packageName.equals(packages.optString(i, null))) {
                    configured = true;
                    break;
                }
            }
            return configured;
        } catch (Throwable t) {
            SettingsHelper.logd(TAG, "direct package probe filter failed", t);
            return false;
        }
    }

    private static String[] packagesForUidWithoutReentry(Context context, int uid) {
        if (Boolean.TRUE.equals(UID_LOOKUP_GUARD.get())) return null;
        UID_LOOKUP_GUARD.set(Boolean.TRUE);
        try {
            return context.getPackageManager().getPackagesForUid(uid);
        } finally {
            UID_LOOKUP_GUARD.remove();
        }
    }

    /** System-server variant for raw Binder callers; resolves the target rule from calling UID. */
    public static boolean shouldHidePackageForUid(String packageName, int uid) {
        // Package visibility is meaningful only for application callers. PMS
        // invokes AppsFilter while boot-scanning under its own locks; resolving
        // rules there would re-enter PMS and stall system_server.
        if (uid < android.os.Process.FIRST_APPLICATION_UID) return false;
        try {
            Context context = SettingsHelper.sAppContext;
            if (context == null) context = ActivityThread.currentApplication();
            if (context == null) {
                ActivityThread thread = ActivityThread.currentActivityThread();
                if (thread != null) context = thread.getSystemContext();
            }
            if (context == null) return false;
            String[] callers = packagesForUidWithoutReentry(context, uid);
            if (callers == null || callers.length == 0 || callers[0] == null) return false;
            String caller = callers[0];
            if (caller.equals(packageName) || MANAGER_PACKAGE.equals(packageName)) return false;
            if (HideAppListUtils.isCustomRomHideEnabled(context.getContentResolver())
                    && HideAppListUtils.isHiddenPackage(packageName)) {
                return true;
            }
            String raw = SettingsHelper.getHideAppListConfig();
            if (raw == null || raw.isEmpty()) return false;
            JSONObject rules = new JSONObject(raw).optJSONObject("rules");
            JSONObject rule = rules != null ? rules.optJSONObject(caller) : null;
            if (rule == null) return false;
            JSONArray packages = rule.optJSONArray("packages");
            if (packages == null) return false;
            boolean configured = false;
            for (int i = 0; i < packages.length(); i++) {
                if (packageName.equals(packages.optString(i, null))) { configured = true; break; }
            }
            return configured;
        } catch (Throwable t) {
            return false;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List filterPackageListForUid(List source, int uid) {
        try {
            Context context = SettingsHelper.sAppContext;
            if (context == null) context = ActivityThread.currentApplication();
            if (context == null) {
                ActivityThread thread = ActivityThread.currentActivityThread();
                if (thread != null) context = thread.getSystemContext();
            }
            if (context == null || source == null || source.isEmpty()) return source;
            String[] callers = packagesForUidWithoutReentry(context, uid);
            if (callers == null || callers.length == 0 || callers[0] == null) return source;
            String caller = callers[0];
            // (1) Danh sách ẩn theo cấu hình (kaorios_hide_app_list_targets) — có thể rỗng.
            HashSet<String> configured = new HashSet<>();
            String raw = SettingsHelper.getHideAppListConfig();
            if (raw != null) {
                JSONObject rules = new JSONObject(raw).optJSONObject("rules");
                JSONObject rule = rules != null ? rules.optJSONObject(caller) : null;
                JSONArray packages = rule != null ? rule.optJSONArray("packages") : null;
                if (packages != null) {
                    for (int i = 0; i < packages.length(); i++) configured.add(packages.optString(i));
                }
            }
            // (2) Chính sách HMA — ẩn theo callingUid/user, cấu hình kaorios_hma_config.
            //     Rỗng config -> allow-all (no-op), nên vẫn an toàn khi chỉ dùng danh sách KaoriOS.
            android.content.ContentResolver cr = context.getContentResolver();
            int userId = HmaPolicyEngine.userIdOf(uid);
            boolean customRomHide = HideAppListUtils.isCustomRomHideEnabled(cr);
            ArrayList filtered = new ArrayList(source.size());
            for (Object item : source) {
                String name = packageNameOf(item);
                boolean isCustomRomHidden = customRomHide && HideAppListUtils.isHiddenPackage(name);
                boolean hide = name != null
                        && !caller.equals(name) && !MANAGER_PACKAGE.equals(name)
                        && (configured.contains(name)
                            || isCustomRomHidden
                            || HmaPolicyEngine.shouldHidePackageForCaller(cr, uid, name, userId));
                if (!hide) filtered.add(item);
            }
            return filtered;
        } catch (Throwable t) {
            return source;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static ParceledListSlice filterPackageSliceForUid(ParceledListSlice source, int uid) {
        if (source == null) return null;
        return new ParceledListSlice(filterPackageListForUid(source.getList(), uid));
    }

    /** Android 17 replaces the binder return type for getInstalledPackages with PackageInfoList. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static PackageInfoList filterPackageInfoListForUid(PackageInfoList source, int uid) {
        if (source == null) return null;
        try {
            List original = source.getList();
            List filtered = filterPackageListForUid(original, uid);
            return filtered == original ? source : new PackageInfoList(filtered);
        } catch (Throwable ignored) {
            return source;
        }
    }

    public static String[] filterPackageNames(String[] source) {
        if (source == null) return null;
        ArrayList<String> result = new ArrayList<>(source.length);
        for (String packageName : source) {
            if (!shouldHidePackage(packageName)) result.add(packageName);
        }
        return result.toArray(new String[0]);
    }

    public static String[] filterPackageNamesForUid(String[] source, int uid) {
        if (source == null) return null;
        ArrayList<String> result = new ArrayList<>(source.length);
        for (String packageName : source) {
            if (!shouldHidePackageForUid(packageName, uid)) result.add(packageName);
        }
        return result.toArray(new String[0]);
    }

    public static ResolveInfo filterResolveInfo(ResolveInfo source) {
        if (source == null) return null;
        ArrayList<ResolveInfo> one = new ArrayList<>(1);
        one.add(source);
        List<ResolveInfo> filtered = filterPackageList(one);
        return filtered.isEmpty() ? null : filtered.get(0);
    }

    public static ResolveInfo filterResolveInfoForUid(ResolveInfo source, int uid) {
        if (source == null) return null;
        ArrayList<ResolveInfo> one = new ArrayList<>(1);
        one.add(source);
        List<ResolveInfo> filtered = filterPackageListForUid(one, uid);
        return filtered.isEmpty() ? null : filtered.get(0);
    }

    private static String packageNameOf(Object item) {
        if (item instanceof ApplicationInfo) return ((ApplicationInfo) item).packageName;
        if (item instanceof PackageInfo) return ((PackageInfo) item).packageName;
        if (item instanceof LauncherActivityInfo) {
            return ((LauncherActivityInfo) item).getComponentName().getPackageName();
        }
        if (item instanceof ResolveInfo) {
            ComponentInfo component = componentInfoOf((ResolveInfo) item);
            return component != null ? component.packageName : null;
        }
        return null;
    }

    private static ApplicationInfo applicationInfoOf(Object item) {
        if (item instanceof ApplicationInfo) return (ApplicationInfo) item;
        if (item instanceof PackageInfo) return ((PackageInfo) item).applicationInfo;
        if (item instanceof ResolveInfo) {
            ComponentInfo component = componentInfoOf((ResolveInfo) item);
            return component != null ? component.applicationInfo : null;
        }
        return null;
    }

    private static ComponentInfo componentInfoOf(ResolveInfo info) {
        if (info.activityInfo != null) return info.activityInfo;
        if (info.serviceInfo != null) return info.serviceInfo;
        return info.providerInfo;
    }

    // Settings$NameValueCache.getStringForUser -> ẩn trạng thái dev options khỏi app đích ----------
    // Trả về "0" khi gói đang gọi bị ẩn VÀ khoá là một trong adb/dev-settings; null = giữ giá trị
    // thật (đường phổ biến, nên phải rẻ). getStringForUser chạy TRONG tiến trình app đọc Settings,
    // nên currentApplication() chính là gói cần kiểm tra.
    //
    // Smali (chèn ở ĐẦU getStringForUser, sau khi có tham số name):
    //   invoke-static {vCr, vName}, Landroid/security/kaorios/KaoriosHooks;->
    //       hideDevStatusValue(Landroid/content/ContentResolver;Ljava/lang/String;)Ljava/lang/String;
    //   move-result-object vHide
    //   if-nez vHide, :return_hide   # khác null thì return thẳng vHide ("0")
    public static String hideDevStatusValue(ContentResolver cr, String name) {
        try {
            if (!HideDeveloperStatusUtils.isDeveloperSetting(name)
                    || HideDeveloperStatusUtils.isLookupInProgress()
                    || isBootOrSystemUid()) {
                return null;
            }
            Context ctx = ActivityThread.currentApplication();
            String pkg = (ctx != null) ? ctx.getPackageName() : null;
            if (pkg != null && HideDeveloperStatusUtils.shouldHideDevStatus(cr, pkg, name)) {
                return HideDeveloperStatusUtils.getSpoofedSettingValue(name);
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    /** Compatibility target for framework DEX files produced by toolbox.py <= 2.0.4.0. */
    public static boolean hideDevStatusValue(ContentResolver cr, String packageName, String name) {
        try {
            return !isBootOrSystemUid()
                    && !HideDeveloperStatusUtils.isLookupInProgress()
                    && HideDeveloperStatusUtils.shouldHideDevStatus(cr, packageName, name);
        } catch (Throwable ignore) {
            return false;
        }
    }

    /** Compatibility target for the former NameValueCache boolean hook. */
    public static boolean hideDevStatusValueFromNameValueCache(
            ContentResolver cr, String name, int userId) {
        try {
            if (!HideDeveloperStatusUtils.isDeveloperSetting(name)
                    || HideDeveloperStatusUtils.isLookupInProgress()
                    || isBootOrSystemUid()) {
                return false;
            }
            Context ctx = ActivityThread.currentApplication();
            String pkg = (ctx != null) ? ctx.getPackageName() : null;
            return pkg != null && HideDeveloperStatusUtils.shouldHideDevStatus(cr, pkg, name);
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static boolean isBootOrSystemUid() {
        return Process.myUid() < 10000;
    }

    // Gói của chính tiến trình hiện tại (ổn định suốt đời tiến trình) — cache sau lần phân giải
    // đầu tiên để không phải tra lại trên hot path. Trả null khi ActivityThread chưa bind.
    private static volatile String sSelfPackage;

    private static String selfPackage() {
        String cached = sSelfPackage;
        if (cached != null) return cached;
        String pkg = null;
        try {
            pkg = ActivityThread.currentPackageName();
            if (pkg == null) {
                Context ctx = SettingsHelper.sAppContext;
                if (ctx == null) ctx = ActivityThread.currentApplication();
                if (ctx != null) pkg = ctx.getPackageName();
            }
        } catch (Throwable ignore) {
        }
        if (pkg != null) sSelfPackage = pkg;   // chỉ cache khi đã có gói thật
        return pkg;
    }

    // --- helpers ----------------------------------------------------------------------------------

    /** Alias attestation nội bộ của TrickyStore — bỏ qua để tránh đệ quy vào chính hook keystore. */
    private static boolean isInternalAttestationAlias(String alias) {
        return "TrickyStoreTeeCheck".equals(alias)
                || "trickystore_attestation_key".equals(alias)
                || "OmkTeeCheck".equals(alias)
                || "omk_attestation_key".equals(alias)
                || "omk_challenge_probe".equals(alias);
    }

    /** Map padding Java -> keymaster enum (AOSP KeymasterUtils). */
    private static Integer paddingValueFor(String name, boolean signature) {
        if (name == null) return null;
        switch (name) {
            case "NONE": return 1;         // KM_PAD_NONE
            case "RSA_OAEP": return 2;     // KM_PAD_RSA_OAEP
            case "RSA_PSS": return 5;      // KM_PAD_RSA_PSS
            case "RSA_PKCS1": return signature ? 3 : 4;   // SIGN / ENCRYPT
            default: return null;
        }
    }

    private static byte[] attestationProp(String prop, String fallback) {
        try {
            String value = android.os.SystemProperties.get(prop, "");
            if (value == null || value.isEmpty() || "unknown".equals(value)) value = fallback;
            return value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return fallback != null ? fallback.getBytes(java.nio.charset.StandardCharsets.UTF_8) : null;
        }
    }

    private static byte[] encodeCertificateChain(List<Certificate> chain) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        for (Certificate cert : chain) {
            baos.write(cert.getEncoded());
        }
        return baos.toByteArray();
    }

    private static Object getFieldValue(Object obj, String fieldName) {
        Class<?> clazz = obj != null ? obj.getClass() : null;
        while (clazz != null) {
            try {
                Field field = clazz.getDeclaredField(fieldName);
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

    /** Đọc field int từ SPI an toàn theo kiểu version-tolerant (12 -> 17). */
    private static int getIntField(Object obj, String fieldName, int def) {
        Object v = getFieldValue(obj, fieldName);
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        return def;
    }

    private static int readIntField(Object instance, String name, int fallback) {
        if (instance == null) return fallback;
        try {
            Class<?> c = instance.getClass();
            while (c != null) {
                try {
                    Field field = c.getDeclaredField(name);
                    field.setAccessible(true);
                    return field.getInt(instance);
                } catch (NoSuchFieldException e) {
                    c = c.getSuperclass();
                }
            }
        } catch (Throwable ignore) {
        }
        return fallback;
    }
}
