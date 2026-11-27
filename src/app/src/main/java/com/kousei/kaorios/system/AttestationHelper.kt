package com.kousei.kaorios.system

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import com.kousei.kaorios.nativebridge.NativeToolbox
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.UUID

object AttestationHelper {
    private const val KEYSTORE_ALIAS = "kaorios_attestation_key"
    private const val ATTESTATION_EXTENSION_OID = "1.3.6.1.4.1.11129.2.1.17"

    fun isBootloaderUnlocked(): Boolean = getAttestationData()?.isUnlocked ?: false

    fun getVerifiedBootHash(): String? = getAttestationData()?.bootHash

    fun checkTeeStatus(): String {
        val alias = "tee_test_key_${UUID.randomUUID()}"
        var keyStore: KeyStore? = null
        return try {
            keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)

            val generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                "AndroidKeyStore"
            )
            generator.initialize(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
            )
            val keyPair = generator.generateKeyPair()
            val factory = KeyFactory.getInstance(keyPair.private.algorithm, "AndroidKeyStore")
            val keyInfo = factory.getKeySpec(keyPair.private, KeyInfo::class.java)
            if (keyInfo.isInsideSecureHardware) "Working" else "Broken"
        } catch (_: Exception) {
            "Broken"
        } finally {
            try {
                keyStore?.deleteEntry(alias)
            } catch (_: Exception) {
                // Best-effort cleanup.
            }
        }
    }

    data class AttestationData(val isUnlocked: Boolean, val bootHash: String?)

    private fun getAttestationData(): AttestationData? {
        val alias = "${KEYSTORE_ALIAS}_${UUID.randomUUID()}"
        var keyStore: KeyStore? = null
        try {
            keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)

            val generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                "AndroidKeyStore"
            )
            val challenge = UUID.randomUUID().toString().toByteArray()
            generator.initialize(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setAttestationChallenge(challenge)
                    .build()
            )
            generator.generateKeyPair()

            val chain = keyStore.getCertificateChain(alias)
            val cert = chain?.firstOrNull() as? X509Certificate ?: return null
            val extension = cert.getExtensionValue(ATTESTATION_EXTENSION_OID) ?: return null
            return parseAttestationData(extension)
        } catch (_: Exception) {
            return null
        } finally {
            try {
                keyStore?.deleteEntry(alias)
            } catch (_: Exception) {
                // Best-effort cleanup.
            }
        }
    }

    private fun parseAttestationData(extension: ByteArray): AttestationData? {
        val values = NativeToolbox.parseAttestationData(extension) ?: return null
        if (values.size < 2) return null
        return AttestationData(
            isUnlocked = values[0] == "1",
            bootHash = values[1].ifEmpty { null }
        )
    }
}
