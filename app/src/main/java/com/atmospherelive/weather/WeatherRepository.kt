package com.atmospherelive.weather

import android.util.Log
import com.atmospherelive.location.CoordinateValidator
import com.atmospherelive.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

interface WeatherCache {
    fun saveWeather(weather: WeatherData)
    fun getCachedWeather(): WeatherData
}

class SettingsWeatherCache(private val settingsManager: SettingsManager) : WeatherCache {
    override fun saveWeather(weather: WeatherData) = settingsManager.saveWeather(weather)
    override fun getCachedWeather(): WeatherData = settingsManager.getCachedWeather()
}

class WeatherRepository(
    private val cache: WeatherCache,
    private val fetcher: suspend (Double, Double) -> String? = ::defaultOpenMeteoFetch
) {

    constructor(settingsManager: SettingsManager) : this(SettingsWeatherCache(settingsManager))

    suspend fun refreshWeather(lat: Double, lon: Double): WeatherData {
        if (!CoordinateValidator.isValidCoordinates(lat, lon)) {
            logWarn("Invalid coordinates ($lat, $lon); falling back to cached weather")
            return cache.getCachedWeather()
        }

        logInfo("Starting weather sync for lat=$lat, lon=$lon")
        val rawJson = try {
            fetcher(lat, lon)
        } catch (e: Exception) {
            logWarn("Weather fetch exception: ${e.javaClass.simpleName}: ${e.message}")
            null
        }

        if (rawJson == null) {
            logWarn("Weather fetch returned null; using cached fallback")
            return cache.getCachedWeather()
        }

        val parsed = OpenMeteoParser.parseCurrentWeather(rawJson)
        if (parsed == null) {
            logWarn("Weather JSON parse failed; using cached fallback")
            return cache.getCachedWeather()
        }

        logInfo("Weather parsed successfully: ${parsed.condition}, ${parsed.temperatureC}C")
        cache.saveWeather(parsed)
        return parsed
    }

    fun getCachedWeather(): WeatherData = cache.getCachedWeather()

    companion object {
        private const val TAG = "WeatherRepository"

        private fun logInfo(msg: String) {
            runCatching { Log.d(TAG, msg) }
        }

        private fun logWarn(msg: String) {
            runCatching { Log.w(TAG, msg) }
        }

        suspend fun defaultOpenMeteoFetch(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
            val urlString =
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,precipitation,weather_code,cloud_cover,wind_speed_10m"
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
            }
            try {
                val code = connection.responseCode
                logInfo("Open-Meteo HTTP status: $code")
                if (code in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    logWarn("Open-Meteo non-2xx HTTP status: $code")
                    null
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}
