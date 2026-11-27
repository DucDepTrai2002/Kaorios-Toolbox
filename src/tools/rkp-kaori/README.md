# RKP V1 Kaori: On-Device Remote Key Provisioning Specification

## 1. Executive Summary and Cryptographic Mechanism

`tools/rkp-kaori` is an on-device Remote Key Provisioning (RKP) toolchain engineered for Qualcomm KeyMint firmware architectures where modern `CSR_V2` operations (TrustZone TA command `0x3122`) fail or return `-40` (`STATUS_NOT_IMPLEMENTED`).

### Vulnerability and Mechanism
In Qualcomm KeyMint firmware featuring PureSoft RKP contexts, the Hardware-Bound Key (HBK) used to authenticate Certificate Signing Requests (CSR) is initialized to a constant 32-byte zero buffer (`0x00 * 32`). This implementation flaw allows the toolchain to construct a valid `COSE_Mac0` tag over generated `keysToSign` using HMAC-SHA256 initialized via HKDF (`salt=zeros`, `info="Key to MAC public keys"`). The forged request is then submitted through the platform's legacy **V1 AIDL** interface `IRemotelyProvisionedComponent.generateCertificateRequest()`.

```
RKP V1 Provisioning Pipeline
┌────────────────────────────────────────────────────────────────────────┐
│                        Local Android Device                            │
│  1. Generate EC secp256r1 (P-256) Keypair (Private key remains local)  │
│  2. Compute COSE_Mac0 MAC tag via HKDF(HBK=0, "Key to MAC public keys")│
│  3. Query EEK (Endpoint Encryption Key) from Google RKP backend        │
│  4. Invoke IRemotelyProvisionedComponent.generateCertificateRequest()  │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │ HTTPS POST (CSR Payload)
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│                Google RKP Backend Server (remoteprovisioning)          │
│  Endpoint: remoteprovisioning.googleapis.com/v1:signCertificates       │
│  ├── Validates forged COSE_Mac0 signature against PureSoft root        │
│  └── Issues authentic 4-certificate X.509 attestation chain            │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │ Returns X.509 Certificate Chain
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│                    Generated Output Artifacts                          │
│  ├── keybox.xml (SEC1 PEM Private Key + 4-Certificate Chain)           │
│  ├── attest_key_priv.pem (SEC1 EC Private Key)                         │
│  └── cert_chain.der (Raw DER Encoded Chain)                            │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Directory Structure and Component Inventory

| File / Directory | Component Type | Functional Responsibility |
|---|---|---|
| `install.sh` | Shell Deployment Script | Extracts `IRemotelyProvisionedComponent` AIDL stubs from `/apex`, stages JAR, generates `provision.sh` |
| `rkpkaori.jar` | Java Bytecode Payload | Full standalone execution engine executed via Android `/system/bin/app_process` |
| `src/RkpKaori.java` | Core Execution Pipeline | Coordinates key generation, COSE encoding, Binder transactions, and HTTP dispatches |
| `src/CborValue.java` | Lightweight CBOR Parser | Zero-dependency Concise Binary Object Representation (CBOR) serializer/deserializer |
| `src/Stubs.java` | Reflection Shim | Reflective adapter for hidden platform Binder and `ServiceManager` APIs |

---

## 3. Deployment and Operational Execution

### 3.1 Device Prerequisites
- **Root Privileges**: KernelSU, Magisk, or APatch providing unconstrained root shell (`su`).
- **Qualcomm KeyMint V1**: Firmware exposing `android.hardware.security.keymint.IRemotelyProvisionedComponent/default` with a PureSoft HBK context.
- **Network Egress**: Outbound HTTPS connectivity to `remoteprovisioning.googleapis.com` (proxies and TUN routing supported).

### 3.2 Provisioning Workflow
```bash
# 1. Gain root privileges on target device
su

# 2. Execute local deployment script
sh /path/to/rkp-kaori/install.sh

# 3. Mint fresh Keybox XML (~60-120 seconds execution time)
sh /data/local/tmp/rkp-kaori/provision.sh /sdcard/Keybox_Output
```

### 3.3 Output Artifacts
The output directory contains:
- `keybox.xml`: Google 4-certificate chain (`Leaf -> Droid CA3 -> Droid CA2 -> Key Attestation CA1`) paired with SEC1 private key, formatted for direct consumption by TrickyStore and Kaorios Framework.
- `attest_key_priv.pem`: SEC1-encoded private key (`BEGIN EC PRIVATE KEY`).
- `cert_chain.der`: Raw DER-encoded certificate chain.

---

## 4. Cryptographic and Platform Invariants

1. **SEC1 Format Requirement**:
   - The private key is strictly formatted using SEC1 (`BEGIN EC PRIVATE KEY`). Standard PKCS#8 formatting (`BEGIN PRIVATE KEY`) is rejected by downstream BouncyCastle `PEMParser` implementations.
2. **Device-Independent Anonymity**:
   - The generated certificate chain binds strictly to the newly generated public key hash. It carries zero device serial numbers, IMEIs, MAC addresses, or model strings. A generated keybox can be transferred and deployed across distinct physical devices.
3. **15-Day Certificate Lifetime**:
   - Google-issued RKP leaf certificates carry an expiration validity of approximately 15 days. Re-running the provisioning pipeline mints an entirely fresh keypair; certificate revocation on one key has zero cryptographic impact on subsequent keys.
4. **Bootloader Approval Metadata**:
   - The `provisionInfo` extension reflects the bootloader state of the signing device at the moment of TA generation. Devices with locked bootloaders issue `APPROVED` certificates, whereas unlocked bootloaders report `NOT_APPROVED`.
5. **Dynamic AIDL Extraction**:
   - `install.sh` extracts AIDL proxy classes directly from the target device's `/apex/com.android.rkpd/` partition, ensuring Binder transaction codes match the active platform kernel ABI.

---

## 5. Provenance and Research Credits

- **Kanxue Security Research** (`thread-293244`): Foundational research on Qualcomm KeyMint PureSoft RKP context exploitation and `COSE_Mac0` derivation.
- **Duck ToolBox**: Architectural reference for modern `CSR_V2` KeyMint interfaces.
