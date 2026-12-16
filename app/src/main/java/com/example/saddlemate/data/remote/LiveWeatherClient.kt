package com.example.saddlemate.data.remote

import com.example.saddlemate.domain.WeatherConditions
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Fetches live local weather + overnight minimum temperature + solar radiation + 24h precipitation
 * from Open-Meteo (HTTPS, free, no API key required, powered by DWD ICON models in Germany).
 *
 * Supplies exact real-time inputs for the Equine Fructan Calendar & Heat Stress Traffic Light.
 */
@Singleton
class LiveWeatherClient @Inject constructor() {

    suspend fun fetchCurrent(lat: Double, lon: Double, locationLabel: String = "Aktueller Standort"): Result<WeatherConditions> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                        "&current=temperature_2m,relative_humidity_2m,weather_code,cloud_cover,shortwave_radiation" +
                        "&daily=temperature_2m_min,precipitation_sum&timezone=auto&forecast_days=1",
                    lat,
                    lon,
                )
                val body = fetchJson(url)
                parseOpenMeteo(body, locationLabel)
            }
        }

    private fun fetchJson(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "SaddleMate-Android/1.0")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("Wetterdienst antwortete mit HTTP ${conn.responseCode}")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseOpenMeteo(jsonText: String, locationLabel: String): WeatherConditions {
        val root = JSONObject(jsonText)
        val current = root.getJSONObject("current")
        val daily = root.optJSONObject("daily")

        val tempC = current.getDouble("temperature_2m")
        val humidity = current.optInt("relative_humidity_2m", 60).coerceIn(0, 100)
        val weatherCode = current.optInt("weather_code", 0)
        val cloudCover = current.optInt("cloud_cover", 40)
        val radiation = current.optDouble("shortwave_radiation", 0.0)

        val nightMin = daily?.optJSONArray("temperature_2m_min")?.optDouble(0, tempC - 6.0)
            ?.takeIf { !it.isNaN() } ?: (tempC - 6.0)
        val rain24h = daily?.optJSONArray("precipitation_sum")?.optDouble(0, 0.0)
            ?.takeIf { !it.isNaN() } ?: 0.0

        val isSunny = (weatherCode in listOf(0, 1, 2) && cloudCover < 55) || radiation >= 320.0
        val cal = Calendar.getInstance()

        return WeatherConditions(
            temperatureC = tempC,
            humidityPct = humidity,
            nightMinTempC = nightMin,
            sunny = isSunny,
            radiationWm2 = radiation,
            rainMm24h = rain24h,
            monthOfYear = cal.get(Calendar.MONTH) + 1,
            hourOfDay = cal.get(Calendar.HOUR_OF_DAY),
            weatherCode = weatherCode,
            isLiveWeather = true,
            locationLabel = locationLabel,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }
}
