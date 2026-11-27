package com.kousei.kaorios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class KeyboxCertificateDetail(
    val algorithm: String,
    val count: Int
)

internal data class KeyboxItem(
    val id: Long,
    val name: String,
    val deviceId: String?,
    val status: String,
    val downloadUrl: String,
    val source: String,
    val uploadedAt: String?,
    val isRkp: Boolean,
    val certificateCount: Int,
    val algorithms: List<String> = emptyList(),
    val certificateDetails: List<KeyboxCertificateDetail> = emptyList()
)

internal data class KeyboxStatus(
    val status: String,
    val totalValid: Int?,
    val lastUpdated: String?,
    val keyboxes: List<KeyboxItem> = emptyList()
)

internal object KeyboxStatusRepository {
    const val STATUS_URL = "https://keybox.hzzmonet.io.vn/api/status"

    suspend fun fetch(url: String = STATUS_URL): KeyboxStatus = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "KaoriosToolbox/1.0")
        try {
            if (connection.responseCode !in 200..299) throw IOException("Status HTTP ${connection.responseCode}")
            if (connection.url.protocol != "https" && url == STATUS_URL) throw IOException("Insecure status redirect")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.isBlank()) throw IOException("Empty status response")
            try {
                val json = JSONObject(body)
                val status = (json.opt("status") as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw IOException("Missing keybox status")
                val totalValid = json.opt("total_valid")?.takeIf { it is Number }?.let { (it as Number).toInt() }
                val lastUpdated = (json.opt("last_updated") as? String)?.takeIf { it.isNotBlank() }

                val keyboxesList = mutableListOf<KeyboxItem>()
                val keyboxesArray = json.optJSONArray("keyboxes")
                if (keyboxesArray != null) {
                    for (i in 0 until keyboxesArray.length()) {
                        val kbObj = keyboxesArray.optJSONObject(i) ?: continue
                        val id = kbObj.optLong("id", -1L)
                        val name = kbObj.optString("name", "Keybox #$id")
                        val deviceId = kbObj.optString("device_id").takeIf { it.isNotBlank() }
                        val kbStatus = kbObj.optString("status", "unknown")
                        val downloadUrl = kbObj.optString("download_url", "")
                        val source = kbObj.optString("source", "user_upload")
                        val uploadedAt = kbObj.optString("uploaded_at").takeIf { it.isNotBlank() }
                        val isRkp = kbObj.optBoolean("is_rkp", false)
                        val certCount = kbObj.optInt("certificate_count", 0)

                        val algorithms = mutableListOf<String>()
                        val algsArray = kbObj.optJSONArray("algorithms")
                        if (algsArray != null) {
                            for (j in 0 until algsArray.length()) {
                                val alg = algsArray.optString(j)
                                if (!alg.isNullOrBlank()) algorithms.add(alg)
                            }
                        }

                        val certDetails = mutableListOf<KeyboxCertificateDetail>()
                        val detailsArray = kbObj.optJSONArray("certificate_details")
                        if (detailsArray != null) {
                            for (k in 0 until detailsArray.length()) {
                                val dObj = detailsArray.optJSONObject(k) ?: continue
                                val alg = dObj.optString("algorithm", "unknown")
                                val count = dObj.optInt("count", 0)
                                certDetails.add(KeyboxCertificateDetail(alg, count))
                            }
                        }

                        if (id > 0 && downloadUrl.isNotBlank()) {
                            keyboxesList.add(
                                KeyboxItem(
                                    id = id,
                                    name = name,
                                    deviceId = deviceId,
                                    status = kbStatus,
                                    downloadUrl = downloadUrl,
                                    source = source,
                                    uploadedAt = uploadedAt,
                                    isRkp = isRkp,
                                    certificateCount = certCount,
                                    algorithms = algorithms,
                                    certificateDetails = certDetails
                                )
                            )
                        }
                    }
                }

                KeyboxStatus(status, totalValid, lastUpdated, keyboxesList)
            } catch (e: org.json.JSONException) {
                throw IOException("Malformed status response", e)
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadKeybox(downloadUrl: String): String = withContext(Dispatchers.IO) {
        val connection = URL(downloadUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/xml, text/xml, */*")
        connection.setRequestProperty("User-Agent", "KaoriosToolbox/1.0")
        try {
            if (connection.responseCode !in 200..299) throw IOException("Download HTTP ${connection.responseCode}")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.isBlank()) throw IOException("Empty keybox payload")
            body
        } finally {
            connection.disconnect()
        }
    }
}
