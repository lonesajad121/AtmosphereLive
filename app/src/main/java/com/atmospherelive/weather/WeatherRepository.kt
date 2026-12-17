package com.atmospherelive.weather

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
            return cache.getCachedWeather()
        }

        val rawJson = try {
            fetcher(lat, lon)
        } catch (_: Exception) {
            null
        } ?: return cache.getCachedWeather()

        val parsed = OpenMeteoParser.parseCurrentWeather(rawJson)
            ?: return cache.getCachedWeather()

        cache.saveWeather(parsed)
        return parsed
    }

    fun getCachedWeather(): WeatherData = cache.getCachedWeather()

    companion object {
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
                if (connection.responseCode in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    null
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}
