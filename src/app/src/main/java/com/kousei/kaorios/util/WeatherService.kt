package com.kousei.kaorios.util

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class WeatherInfo(
    val tempC: Int,
    val feelsLikeC: Int,
    val description: String,
    val humidity: Int,
    val windKph: Int,
    val area: String
)

object WeatherService {
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    /*
     * Fetch thời tiết thông minh:
     * Ưu tiên Open-Meteo (nếu có lat/lon). Fallback về wttr.in (nếu null tọa độ hoặc lỗi).
     */
    fun fetchCurrent(lat: Double? = null, lon: Double? = null, areaName: String = ""): WeatherInfo? {
        // 1. Thử Open-Meteo nếu có tọa độ
        if (lat != null && lon != null) {
            val openMeteoData = fetchFromOpenMeteo(lat, lon, areaName)
            if (openMeteoData != null) {
                return openMeteoData
            }
        }

        // 2. Fallback về wttr.in (Auto IP) nếu không có tọa độ hoặc Open-Meteo lỗi
        return fetchFromWttr()
    }

    private fun fetchFromOpenMeteo(lat: Double, lon: Double, areaName: String): WeatherInfo? {
        return try {
            val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
                .addQueryParameter("latitude", lat.toString())
                .addQueryParameter("longitude", lon.toString())
                .addQueryParameter("timezone", "auto")
                .addQueryParameter(
                    "current",
                    "temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,weather_code"
                )
                .build()

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "KaoriosToolbox/1.0 (Android)")
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null

                val root = JSONObject(body)
                val current = root.optJSONObject("current") ?: return null
                val wmoCode = current.optInt("weather_code", -1)

                WeatherInfo(
                    tempC = current.optDouble("temperature_2m", 0.0).toInt(),
                    feelsLikeC = current.optDouble("apparent_temperature", 0.0).toInt(),
                    description = getWmoDescription(wmoCode),
                    humidity = current.optInt("relative_humidity_2m", 0),
                    windKph = current.optDouble("wind_speed_10m", 0.0).toInt(),
                    area = areaName
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchFromWttr(): WeatherInfo? {
        return try {
            val req = Request.Builder()
                .url("https://wttr.in/?format=j1")
                .header("User-Agent", "KaoriosToolbox/1.0 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = JSONObject(body)
                val current = root.getJSONArray("current_condition").getJSONObject(0)
                val nearestArea = root.optJSONArray("nearest_area")?.optJSONObject(0)
                val fetchedAreaName = nearestArea?.optJSONArray("areaName")?.optJSONObject(0)?.optString("value") ?: ""
                val country = nearestArea?.optJSONArray("country")?.optJSONObject(0)?.optString("value") ?: ""
                val area = listOf(fetchedAreaName, country).map { it.trim() }.filter { it.isNotBlank() }.joinToString(", ")
                val desc = current.optJSONArray("weatherDesc")?.optJSONObject(0)?.optString("value") ?: "—"
                WeatherInfo(
                    tempC = current.optString("temp_C", "0").toIntOrNull() ?: 0,
                    feelsLikeC = current.optString("FeelsLikeC", "0").toIntOrNull() ?: 0,
                    description = desc,
                    humidity = current.optString("humidity", "0").toIntOrNull() ?: 0,
                    windKph = current.optString("windspeedKmph", "0").toIntOrNull() ?: 0,
                    area = area
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun getWmoDescription(code: Int): String {
        return when (code) {
            0 -> "Clear sky"
            1, 2, 3 -> "Partly cloudy"
            45, 48 -> "Fog"
            51, 53, 55 -> "Drizzle"
            61, 63, 65 -> "Rain"
            71, 73, 75 -> "Snow"
            80, 81, 82 -> "Rain showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "—"
        }
    }
}