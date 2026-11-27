package android.security.kaorios;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;

import java.lang.reflect.Constructor;

/**
 * Spoofs {@link PackageInfo#signatures} and {@link PackageInfo#signingInfo} for
 * {@code com.google.android.gms} and {@code com.android.vending} using the official
 * Google Play Services X.509 certificate (FakeGApps / microG compatibility).
 *
 * <p>Uses lazy-init cached reflection for {@code android.content.pm.SigningDetails}
 * and {@code SigningInfo(SigningDetails)} so the framework module has no compile-time
 * hidden API dependency. Fails closed (returns {@code pi} unchanged) on any error.
 *
 * @hide
 */
public final class FakeGAppsSignatureService {
    private static final String GMS_PACKAGE = "com.google.android.gms";
    private static final String VENDING_PACKAGE = "com.android.vending";
    private static final int SIGNING_BLOCK_V3 = 3;

    // Official Google Play Services signing certificate (1095B DER,
    // SHA-1: 38918a453d07199354f8b19af05ec6562ced5788,
    // SHA-256: f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83),
    // matching whew-inc/FakeGApps FakeSignatures._x509cert.
    private static final String FAKE_GMS_SIGNATURE_HEX =
            "308204433082032ba003020102020900c2e08746644a308d300d06092a864886f70d010104050030"
            + "74310b3009060355040613025553311330110603550408130a43616c69666f726e69613116301406"
            + "03550407130d4d6f756e7461696e205669657731143012060355040a130b476f6f676c6520496e63"
            + "2e3110300e060355040b1307416e64726f69643110300e06035504031307416e64726f6964301e17"
            + "0d3038303832313233313333345a170d3336303130373233313333345a3074310b30090603550406"
            + "13025553311330110603550408130a43616c69666f726e6961311630140603550407130d4d6f756e"
            + "7461696e205669657731143012060355040a130b476f6f676c6520496e632e3110300e060355040b"
            + "1307416e64726f69643110300e06035504031307416e64726f696430820120300d06092a864886f7"
            + "0d01010105000382010d00308201080282010100ab562e00d83ba208ae0a966f124e29da11f2ab56"
            + "d08f58e2cca91303e9b754d372f640a71b1dcb130967624e4656a7776a92193db2e5bfb724a91e77"
            + "188b0e6a47a43b33d9609b77183145ccdf7b2e586674c9e1565b1f4c6a5955bff251a63dabf9c55c"
            + "27222252e875e4f8154a645f897168c0b1bfc612eabf785769bb34aa7984dc7e2ea2764cae8307d8"
            + "c17154d7ee5f64a51a44a602c249054157dc02cd5f5c0e55fbef8519fbe327f0b1511692c5a06f19"
            + "d18385f5c4dbc2d6b93f68cc2979c70e18ab93866b3bd5db8999552a0e3b4c99df58fb918bedc182"
            + "ba35e003c1b4b10dd244a8ee24fffd333872ab5221985edab0fc0d0b145b6aa192858e79020103a3"
            + "81d93081d6301d0603551d0e04160414c77d8cc2211756259a7fd382df6be398e4d786a53081a606"
            + "03551d2304819e30819b8014c77d8cc2211756259a7fd382df6be398e4d786a5a178a4763074310b"
            + "3009060355040613025553311330110603550408130a43616c69666f726e69613116301406035504"
            + "07130d4d6f756e7461696e205669657731143012060355040a130b476f6f676c6520496e632e3110"
            + "300e060355040b1307416e64726f69643110300e06035504031307416e64726f6964820900c2e087"
            + "46644a308d300c0603551d13040530030101ff300d06092a864886f70d010104050003820101006d"
            + "d252ceef85302c360aaace939bcff2cca904bb5d7a1661f8ae46b2994204d0ff4a68c7ed1a531ec4"
            + "595a623ce60763b167297a7ae35712c407f208f0cb109429124d7b106219c084ca3eb3f9ad5fb871"
            + "ef92269a8be28bf16d44c8d9a08e6cb2f005bb3fe2cb96447e868e731076ad45b33f6009ea19c161"
            + "e62641aa99271dfd5228c5c587875ddb7f452758d661f6cc0cccb7352e424cc4365c523532f73251"
            + "37593c4ae341f4db41edda0d0b1071a7c440f0fe9ea01cb627ca674369d084bd2fd911ff06cdbf2c"
            + "fa10dc0f893ae35762919048c7efc64c7144178342f70581c9de573af55b390dd7fdb9418631895d"
            + "5f759f30112687ff621410c069308a";

    private static volatile Signature sFakeSignature;
    private static volatile SigningInfo sFakeSigningInfo;
    private static volatile boolean sReflectionFailed;

    private FakeGAppsSignatureService() {
    }

    public static PackageInfo spoofPackageInfo(PackageInfo pi, long flags) {
        return spoofPackageInfo(pi, flags, SettingsHelper.isFakeGappsSpoofEnabled());
    }

    @SuppressWarnings("deprecation")
    static PackageInfo spoofPackageInfo(PackageInfo pi, long flags, boolean enabled) {
        if (!enabled || pi == null) {
            return pi;
        }
        if (!GMS_PACKAGE.equals(pi.packageName) && !VENDING_PACKAGE.equals(pi.packageName)) {
            return pi;
        }
        try {
            if ((flags & PackageManager.GET_SIGNATURES) != 0 || pi.signatures != null) {
                Signature sig = getFakeSignature();
                if (sig != null) {
                    pi.signatures = new Signature[] { sig };
                }
            }
            if ((flags & PackageManager.GET_SIGNING_CERTIFICATES) != 0 || pi.signingInfo != null) {
                SigningInfo info = getFakeSigningInfo();
                if (info != null) {
                    pi.signingInfo = info;
                }
            }
        } catch (Throwable ignored) {
            // Fail-closed: leave pi as-is on any unexpected error.
        }
        return pi;
    }

    private static Signature getFakeSignature() {
        Signature sig = sFakeSignature;
        if (sig == null) {
            sig = new Signature(FAKE_GMS_SIGNATURE_HEX);
            sFakeSignature = sig;
        }
        return sig;
    }

    private static SigningInfo getFakeSigningInfo() {
        if (sReflectionFailed) {
            return null;
        }
        SigningInfo cached = sFakeSigningInfo;
        if (cached != null) {
            return cached;
        }
        synchronized (FakeGAppsSignatureService.class) {
            if (sReflectionFailed) {
                return null;
            }
            if (sFakeSigningInfo != null) {
                return sFakeSigningInfo;
            }
            try {
                Class<?> signingDetailsClass = Class.forName("android.content.pm.SigningDetails");
                Constructor<?> detailsCtor = signingDetailsClass.getConstructor(
                        Signature[].class, int.class);
                Object details = detailsCtor.newInstance(
                        new Signature[] { getFakeSignature() }, SIGNING_BLOCK_V3);
                Constructor<SigningInfo> infoCtor = SigningInfo.class.getConstructor(
                        signingDetailsClass);
                SigningInfo info = infoCtor.newInstance(details);
                sFakeSigningInfo = info;
                return info;
            } catch (Throwable t) {
                sReflectionFailed = true;
                return null;
            }
        }
    }
}
