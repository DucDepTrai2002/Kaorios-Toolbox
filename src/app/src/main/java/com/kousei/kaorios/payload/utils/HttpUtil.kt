package com.kousei.kaorios.payload.utils

import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.net.URI
import java.nio.file.Paths
import java.util.concurrent.TimeUnit

object HttpUtil {

    internal val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain ->
            val originalRequest = chain.request()
            val prefs = PreferencesUtil()
            val newRequest = originalRequest.newBuilder()
                .header(
                    "User-Agent",
                    if (prefs.perfGetBoolean("isCustomUserAgentEnabled"))
                        prefs.perfGet("customUserAgent")
                            ?: UserAgentUtil.DEFAULT_USER_AGENT
                    else UserAgentUtil.DEFAULT_USER_AGENT
                )
                .build()
            chain.proceed(newRequest)
        })
        .build()

    fun getFileNameFromHeaders(headers: Headers, link: String): String {
        val contentDisposition = headers["Content-Disposition"]
        if (contentDisposition != null) {
            val fileNameRegex = "filename=\"?([^\";]+)\"?".toRegex()
            val matchResult = fileNameRegex.find(contentDisposition)
            if (matchResult != null) {
                return matchResult.groupValues[1]
            }
        }
        return Paths.get(URI(link).path.orEmpty()).fileName?.toString()
            ?.takeIf { it.isNotBlank() } ?: "payload.bin"
    }
}
