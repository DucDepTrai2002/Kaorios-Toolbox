package com.kousei.kaorios.data

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import com.google.android.play.core.integrity.IntegrityTokenResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object PlayIntegrityChecker {
    const val DEFAULT_CLOUD_PROJECT_NUMBER: Long = 359916128526L
    const val DEFAULT_SERVER_URL = "https://integrity.hzzmonet.io.vn/api/check"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private suspend fun Task<IntegrityTokenResponse>.await(): IntegrityTokenResponse =
        suspendCancellableCoroutine { cont ->
            addOnSuccessListener { cont.resume(it) }
            addOnFailureListener { cont.resumeWithException(it) }
            addOnCanceledListener { cont.cancel() }
        }

    fun normalizeServerUrl(rawUrl: String): String = PlayIntegrityTransport.normalizeEndpoint(rawUrl)

    suspend fun checkIntegrity(
        context: Context,
        cloudProjectNumber: Long? = null,
        customServerUrl: String? = null
    ): PlayIntegrityResult = withContext(Dispatchers.IO) {
        val project = cloudProjectNumber ?: DEFAULT_CLOUD_PROJECT_NUMBER
        if (project <= 0) return@withContext PlayIntegrityResult(error = "Enter a valid Cloud Project Number.")
        val endpoint = try {
            normalizeServerUrl(customServerUrl?.takeIf { it.isNotBlank() } ?: DEFAULT_SERVER_URL)
        } catch (_: IllegalArgumentException) {
            return@withContext PlayIntegrityResult(error = "Enter a valid HTTPS decode endpoint without credentials, query or fragment.")
        }
        try {
            val nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also {
                SecureRandom().nextBytes(it)
            })
            val manager = IntegrityManagerFactory.create(context.applicationContext)
            val token = manager.requestIntegrityToken(IntegrityTokenRequest.builder()
                .setNonce(nonce).setCloudProjectNumber(project).build()).await().token()
            if (token.isNullOrBlank()) {
                return@withContext PlayIntegrityResult(error = "Play Services returned an empty integrity token.")
            }
            PlayIntegrityTransport.decode(httpClient, PlayIntegrityTransport.request(endpoint, token, project, context.packageName))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Provider/transport messages can contain tokens, request URLs or payloads.
            PlayIntegrityResult(error = "Integrity check failed. Verify Play Services, project configuration and decode server.")
        }
    }
}
