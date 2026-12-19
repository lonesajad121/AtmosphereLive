package com.atmospherelive.weather

import android.util.Log
import com.atmospherelive.location.CoordinateValidator
import com.atmospherelive.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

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
    private val fetcher: suspend (Double, Double) -> String? = ::defaultOpenMeteoFetch,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    constructor(settingsManager: SettingsManager) : this(SettingsWeatherCache(settingsManager))
    constructor(cache: WeatherCache, fetcher: suspend (Double, Double) -> String?) : this(
        cache = cache,
        fetcher = fetcher,
        nowProvider = { System.currentTimeMillis() }
    )

    private val refreshMutex = Mutex()

    suspend fun refreshWeather(lat: Double, lon: Double, forceRefresh: Boolean = false): WeatherData {
        if (!CoordinateValidator.isValidCoordinates(lat, lon)) {
            logWarn("Invalid coordinates ($lat, $lon); falling back to cached weather")
            return cache.getCachedWeather()
        }

        return refreshMutex.withLock {
            val cached = cache.getCachedWeather()
            if (!forceRefresh && isCacheFreshForLocation(cached, lat, lon, nowProvider())) {
                logInfo("Using fresh cached weather for lat=$lat, lon=$lon")
                return@withLock cached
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
                return@withLock cached
            }

            val parsed = OpenMeteoParser.parseCurrentWeather(rawJson)?.copy(
                latitude = lat,
                longitude = lon,
                updatedAtMillis = nowProvider(),
                isFromCache = false
            )
            if (parsed == null) {
                logWarn("Weather JSON parse failed; using cached fallback")
                return@withLock cached
            }

            logInfo("Weather parsed successfully: ${parsed.condition}, ${parsed.temperatureC}C")
            cache.saveWeather(parsed)
            parsed
        }
    }

    private fun isCacheFreshForLocation(
        cached: WeatherData,
        lat: Double,
        lon: Double,
        nowMillis: Long
    ): Boolean {
        if (cached.latitude.isNaN() || cached.longitude.isNaN()) return false
        val ageMillis = nowMillis - cached.updatedAtMillis
        if (ageMillis < 0 || ageMillis >= CACHE_TTL_MS) return false
        return abs(cached.latitude - lat) <= LOCATION_EPSILON_DEG &&
            abs(cached.longitude - lon) <= LOCATION_EPSILON_DEG
    }

    fun getCachedWeather(): WeatherData = cache.getCachedWeather()

    companion object {
        private const val TAG = "WeatherRepository"
        const val CACHE_TTL_MS = 15 * 60 * 1000L
        private const val LOCATION_EPSILON_DEG = 0.01

        private fun logInfo(msg: String) {
            runCatching { Log.d(TAG, msg) }
        }

        private fun logWarn(msg: String) {
            runCatching { Log.w(TAG, msg) }
        }

        fun buildOpenMeteoUrl(lat: Double, lon: Double): String =
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,precipitation,weather_code,cloud_cover,wind_speed_10m,wind_direction_10m" +
                "&hourly=temperature_2m,relative_humidity_2m,precipitation,precipitation_probability,weather_code,cloud_cover,wind_speed_10m,wind_direction_10m" +
                "&forecast_days=1" +
                "&timezone=auto"

        suspend fun defaultOpenMeteoFetch(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
            val urlString = buildOpenMeteoUrl(lat, lon)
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
