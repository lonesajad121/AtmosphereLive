package com.atmospherelive.weather

import org.json.JSONObject

object OpenMeteoParser {

    fun parseCurrentWeather(jsonString: String): WeatherData? {
        if (jsonString.isBlank()) return null
        return try {
            val root = JSONObject(jsonString)
            val current = root.optJSONObject("current") ?: return null
            if (!current.has("temperature_2m") || !current.has("weather_code")) {
                return null
            }

            val temp = current.getDouble("temperature_2m")
            val wmoCode = current.getInt("weather_code")
            val humidity = current.optInt("relative_humidity_2m", 50).coerceIn(0, 100)
            val wind = current.optDouble("wind_speed_10m", 0.0).coerceAtLeast(0.0)
            val clouds = current.optInt("cloud_cover", 0).coerceIn(0, 100)
            val precip = current.optDouble("precipitation", 0.0).coerceAtLeast(0.0)

            WeatherData(
                condition = mapWmoCode(wmoCode),
                temperatureC = temp,
                relativeHumidity = humidity,
                windSpeedKmh = wind,
                cloudCoverPercent = clouds,
                precipitationMm = precip,
                updatedAtMillis = System.currentTimeMillis(),
                isFromCache = false
            )
        } catch (_: Exception) {
            null
        }
    }

    fun mapWmoCode(code: Int): WeatherCondition = when (code) {
        0 -> WeatherCondition.CLEAR
        1, 2 -> WeatherCondition.PARTLY_CLOUDY
        3 -> WeatherCondition.CLOUDY
        45, 48 -> WeatherCondition.FOG
        51, 53, 55, 56, 57, 61, 63, 80, 81 -> WeatherCondition.RAIN
        65, 67, 82 -> WeatherCondition.HEAVY_RAIN
        71, 73, 77, 85 -> WeatherCondition.SNOW
        75, 86 -> WeatherCondition.HEAVY_SNOW
        95, 96, 99 -> WeatherCondition.THUNDERSTORM
        else -> WeatherCondition.CLEAR
    }
}
