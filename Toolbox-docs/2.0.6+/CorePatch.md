# CorePatch Guide — Optional Signature & Downgrade Verification Bypass (Clean Stock ROM)

Optional OS-level smali patches for **clean stock** Android 13–17 `framework.jar` and `services.jar` to permit downgrade installations and bypassed APK signature checks. This module uses pure smali edits and does not require any Kaorios payload DEX class.

> [!WARNING]
> Bypassing Android package signature and downgrade checks permanently weakens OS app-update integrity verification. **Keep this disabled unless you explicitly understand the security implications**, and do not ship it unconditionally.

---

## Option 1: Automated Patcher (`--enable-corepatch`)

```bash
python3 script/kaorios_patcher.py patch-framework \
  --input stock/framework.jar \
  --payload dist/classes.dex \
  --output out/framework.jar \
  --enable-corepatch

python3 script/kaorios_patcher.py patch-services \
  --input stock/services.jar \
  --output out/services.jar \
  --enable-corepatch

python3 script/kaorios_patcher.py verify \
  --framework out/framework.jar \
  --services out/services.jar \
  --payload dist/classes.dex \
  --expect-corepatch
```

---

## Option 2: Manual Smali Reference

### Part A: `framework.jar`

#### 1. `android/content/pm/SigningDetails.smali`
Replace the bodies of each matching method present with constant `true` (`0x1`):
- `checkCapability(Landroid/content/pm/SigningDetails;I)Z`
- `checkCapability(Ljava/lang/String;I)Z`
- `hasAncestorOrSelf(Landroid/content/pm/SigningDetails;)Z`

```smali
.locals 1
const/4 v0, 0x1
return v0
```

#### 2. `android/util/apk/ApkSignatureVerifier.smali`
Locate `.method public static getMinimumSignatureSchemeVersionForTargetSdk(I)I` and replace its body:
```smali
.locals 1
const/4 v0, 0x1
return v0
```

### Part B: `services.jar`

#### 3. `com/android/server/pm/PackageManagerServiceUtils.smali`
1. Locate `.method public static checkDowngrade(...)V` (signature varies slightly across Android 13–17) and replace its body with a no-op return:
   ```smali
   .locals 0
   return-void
   ```
2. Locate `.method public static compareSignatures([Landroid/content/pm/Signature;[Landroid/content/pm/Signature;)I` and replace its body with `SIGNATURE_MATCH` (`0`):
   ```smali
   .locals 1
   const/4 v0, 0x0
   return v0
   ```
