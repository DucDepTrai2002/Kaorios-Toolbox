#!/system/bin/sh
# ============================================================================
# RKP V1 Kaori installer
# Deploys the on-device keybox provisioner. Copy this folder anywhere on the
# device and run as root:  sh install.sh
# ============================================================================
set -eu

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
DEST="/data/local/tmp/rkp-kaori"

[ "$(id -u)" = "0" ] || { echo "ERROR: run as root (su)"; exit 1; }
echo "[1/3] checking environment..."

# --- stage this device's own AIDL apk (version-matched proxy classes) ---
APK=""
CANDIDATES="
/apex/com.android.rkpd/priv-app/RKPD/RKPD.apk
/apex/com.android.rkpd/priv-app/RKPD/RKPDGoogle.apk
/apex/com.android.rkpd/priv-app/RKPDGoogle/RKPDGoogle.apk
/apex/com.android.rkpd/priv-app/com.google.android.rkpd/com.google.android.rkpd.apk
/apex/com.android.rkpd/priv-app/com.android.rkpd/com.android.rkpd.apk
/system/priv-app/RemoteProvisioner/RemoteProvisioner.apk
/system/app/RemoteProvisioner/RemoteProvisioner.apk
/system_ext/priv-app/RemoteProvisioner/RemoteProvisioner.apk
/system/priv-app/RKPD/RKPD.apk
/system/priv-app/RKPDGoogle/RKPDGoogle.apk
"
for c in $CANDIDATES; do
    if [ -f "$c" ]; then
        APK="$c"
        break
    fi
done

if [ -z "$APK" ]; then
    for d in /apex/com.android.rkpd/priv-app/*/ /apex/com.android.rkpd/app/*/; do
        [ -d "$d" ] || continue
        for f in "$d"*.apk; do
            [ -f "$f" ] && APK="$f" && break 2
        done
    done
fi

[ -n "$APK" ] || APK="$(find /apex/com.android.rkpd -name '*.apk' 2>/dev/null | head -1)"
[ -n "$APK" ] || APK="$(find /system /system_ext /product -name '*RemoteProvisioner*.apk' -o -name '*rkpd*.apk' 2>/dev/null | head -1)"
[ -n "$APK" ] || { echo "ERROR: rkpdapp or RemoteProvisioner APK not found on device"; exit 1; }

service check android.hardware.security.keymint.IRemotelyProvisionedComponent/default >/dev/null 2>&1 \
    || ls /dev/smcinvoke >/dev/null 2>&1 \
    || { echo "ERROR: IRemotelyProvisionedComponent HAL unavailable"; exit 1; }

mkdir -p "$DEST"
cp "$APK" "$DEST/rkpdapp.apk" && chmod 644 "$DEST/rkpdapp.apk"

echo "[2/3] deploying jar..."
cp "$SRC_DIR/rkpkaori.jar" "$DEST/rkpkaori.jar"
chmod 644 "$DEST/rkpkaori.jar"

echo "[3/3] writing run script..."
cat > "$DEST/provision.sh" << 'RUNEOF'
#!/system/bin/sh
# Provision a fresh Google-signed keybox entirely on-device.
# usage: sh provision.sh [output-dir]
set -u
DEST="/data/local/tmp/rkp-kaori"
OUT="${1:-$DEST/$(date +%Y%m%d-%H%M%S)}"

[ "$(id -u)" = "0" ] || { echo "ERROR: root required"; exit 1; }
[ -f "$DEST/rkpkaori.jar" ] || { echo "ERROR: rkpkaori.jar missing (rerun install.sh)"; exit 1; }
[ -f "$DEST/rkpdapp.apk" ] || { echo "ERROR: rkpdapp.apk missing (rerun install.sh)"; exit 1; }

mkdir -p "$OUT"
echo "[*] provisioning to: $OUT"
echo "[*] two Google round-trips; can take up to ~2 min on slow networks"

MAIN_CLASS="rkp.RkpKaori"
if ! unzip -p "$DEST/rkpkaori.jar" classes.dex 2>/dev/null | grep -q "RkpKaori"; then
    MAIN_CLASS="rkp.RkpOracle"
fi

LOG=$(CLASSPATH="$DEST/rkpkaori.jar:$DEST/rkpdapp.apk" \
      timeout 150 app_process /system/bin "$MAIN_CLASS" "$OUT" 2>&1) || true
echo "$LOG"

if [ ! -f "$OUT/keybox.xml" ]; then
    echo "$LOG" > "$OUT/error.log"
    echo "FAILED — see $OUT/error.log"
    exit 1
fi

echo "=== keybox.xml ready ($(grep -c 'BEGIN CERTIFICATE' "$OUT/keybox.xml") certs) ==="
echo "    $OUT/keybox.xml        (install into your keystore module of choice)"
echo "    $OUT/attest_key_priv.pem"
echo "    $OUT/cert_chain.der"
RUNEOF
chmod 755 "$DEST/provision.sh"

echo ""
echo "=== INSTALL COMPLETE ==="
echo "usage:  sh $DEST/provision.sh [outdir]   # mint a fresh keybox"
