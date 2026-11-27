package com.kousei.kaorios.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

internal object RealToolboxDataTransport : ToolboxDataTransport {
    override fun downloadString(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        return try {
            if (connection.url.protocol != "https") throw java.io.IOException("Insecure text download")
            if (connection.responseCode !in 200..299) {
                throw java.io.IOException("HTTP ${connection.responseCode} for $url")
            }
            val limit = 1024 * 1024
            connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    if (output.size() + count > limit) throw java.io.IOException("Text download is too large")
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun downloadFile(url: String, destFile: File, marker: File?, version: String?) =
        downloadFile(url, destFile, marker, version) { it.openConnection() as HttpURLConnection }

    internal suspend fun downloadFile(
        url: String, destFile: File, marker: File?, version: String?,
        openConnection: (URL) -> HttpURLConnection
    ) {
        val keybox = destFile.name == "Keybox.xml"
        var target = URL(url)
        if (keybox && target.protocol != "https") throw KeyboxFailure(KeyboxFailure.Code.INSECURE_REDIRECT)
        var redirects = 0
        while (true) {
            val connection = openConnection(target)
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 10000
            if (keybox) {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "KaoriosToolbox/1.0")
                connection.setRequestProperty("Accept", "application/xml, text/xml, application/octet-stream;q=0.9, */*;q=0.1")
            }
            var metadata: KeyboxResponseMetadata? = null
            try {
                val status = connection.responseCode
                val response = KeyboxResponseMetadata(
                    status, connection.contentType, connection.contentLengthLong,
                    connection.url.protocol, connection.url.host, connection.url.path
                )
                metadata = response
                if (keybox && status in listOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location")
                        ?: throw KeyboxFailure(KeyboxFailure.Code.HTTP_ERROR)
                    target = URL(target, location)
                    if (target.protocol != "https") throw KeyboxFailure(KeyboxFailure.Code.INSECURE_REDIRECT)
                    if (++redirects > 5) throw KeyboxFailure(KeyboxFailure.Code.HTTP_ERROR)
                    continue
                }
                if (keybox && connection.url.protocol != "https") throw KeyboxFailure(KeyboxFailure.Code.INSECURE_REDIRECT)
                if (status !in 200..299) {
                    if (keybox) throw KeyboxFailure(KeyboxFailure.Code.HTTP_ERROR)
                    throw java.io.IOException("HTTP $status for $url")
                }
                if (!keybox && target.protocol == "https" && connection.url.protocol != "https") {
                    throw java.io.IOException("Insecure download redirect")
                }
                val job = currentCoroutineContext()
                if (keybox && response.contentLength > KeyboxXmlValidator.MAX_BYTES) {
                    throw KeyboxFailure(KeyboxFailure.Code.RESPONSE_TOO_LARGE)
                }
                connection.inputStream.use { rawInput ->
                    val input = if (keybox) object : java.io.FilterInputStream(rawInput) {
                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                            val count = rawInput.read(buffer, offset, length)
                            if (count > 0) response.actualBytes += count
                            return count
                        }
                    } else rawInput
                    val validator = if (keybox) AtomicDataFile.Validator { staged ->
                        job.ensureActive()
                        metadata.actualBytes = staged.length()
                        val encoding = connection.contentEncoding
                        if (metadata.contentLength >= 0 && (encoding == null || encoding.equals("identity", true)) &&
                            staged.length() != metadata.contentLength) {
                            throw KeyboxFailure(KeyboxFailure.Code.INCOMPLETE_DOWNLOAD)
                        }
                        KeyboxXmlValidator.validate(staged)
                    } else null
                    val limit = if (keybox) KeyboxXmlValidator.MAX_BYTES else Long.MAX_VALUE
                    if (marker != null && version != null) {
                        AtomicDataFile.replaceWithMarker(destFile, input, marker, version, validator, limit)
                    } else {
                        AtomicDataFile.replace(destFile, input, validator, limit)
                    }
                }
                return
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                if (keybox) throw KeyboxFailure(KeyboxFailure.safeCode(error), metadata?.safeDiagnostic())
                throw error
            } finally {
                connection.disconnect()
            }
        }
    }

    override suspend fun fetchKeyboxStatus(): KeyboxStatus = KeyboxStatusRepository.fetch()
}

/** Diagnostic metadata only; no body, PEM, query string or exception message. */
internal data class KeyboxResponseMetadata(
    val responseCode: Int,
    val contentType: String?,
    val contentLength: Long,
    val finalScheme: String,
    val finalHost: String,
    val finalPath: String,
    var actualBytes: Long = 0
) {
    fun safeDiagnostic(): String {
        fun safe(value: String?) = value.orEmpty().filter { it in ' '..'~' }.take(160)
        return "HTTP=$responseCode type=${safe(contentType)} length=$contentLength bytes=$actualBytes " +
            "source=${safe(finalScheme)}://${safe(finalHost)}${safe(finalPath)}"
    }
}
