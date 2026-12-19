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
            if (temp.isNaN() || temp.isInfinite()) return null
            val wmoCode = current.getInt("weather_code")
            val humidity = current.optInt("relative_humidity_2m", 50).coerceIn(0, 100)
            val wind = current.optDouble("wind_speed_10m", 0.0).let { if (it.isNaN()) 0.0 else it.coerceAtLeast(0.0) }
            val windDir = ((current.optInt("wind_direction_10m", 0) % 360) + 360) % 360
            val clouds = current.optInt("cloud_cover", 0).coerceIn(0, 100)
            val precip = current.optDouble("precipitation", 0.0).let { if (it.isNaN()) 0.0 else it.coerceAtLeast(0.0) }
            val precipProb = current.optInt("precipitation_probability", 0).coerceIn(0, 100)

            val hourlyList = parseHourlyForecast(root.optJSONObject("hourly"))

            WeatherData(
                condition = resolveCondition(wmoCode, precip, clouds),
                temperatureC = temp,
                relativeHumidity = humidity,
                windSpeedKmh = wind,
                cloudCoverPercent = clouds,
                precipitationMm = precip,
                updatedAtMillis = System.currentTimeMillis(),
                isFromCache = false,
                windDirectionDeg = windDir,
                precipitationProbability = precipProb,
                hourlyForecast = hourlyList
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseHourlyForecast(hourly: JSONObject?): List<HourlyForecastPoint> {
        if (hourly == null) return emptyList()
        val times = hourly.optJSONArray("time") ?: return emptyList()
        val temps = hourly.optJSONArray("temperature_2m") ?: return emptyList()
        val codes = hourly.optJSONArray("weather_code") ?: return emptyList()
        val humidities = hourly.optJSONArray("relative_humidity_2m")
        val precips = hourly.optJSONArray("precipitation")
        val precipProbs = hourly.optJSONArray("precipitation_probability")
        val clouds = hourly.optJSONArray("cloud_cover")
        val winds = hourly.optJSONArray("wind_speed_10m")
        val windDirs = hourly.optJSONArray("wind_direction_10m")

        val count = minOf(times.length(), temps.length(), codes.length(), 24)
        val result = ArrayList<HourlyForecastPoint>(count)
        for (i in 0 until count) {
            val timeStr = times.optString(i, "")
            val t = temps.optDouble(i, Double.NaN)
            val c = codes.optInt(i, -1)
            if (timeStr.isBlank() || t.isNaN() || t.isInfinite() || c < 0) continue

            val hum = (humidities?.optInt(i, 50) ?: 50).coerceIn(0, 100)
            val p = (precips?.optDouble(i, 0.0) ?: 0.0).let { if (it.isNaN()) 0.0 else it.coerceAtLeast(0.0) }
            val pp = (precipProbs?.optInt(i, 0) ?: 0).coerceIn(0, 100)
            val cl = (clouds?.optInt(i, 0) ?: 0).coerceIn(0, 100)
            val ws = (winds?.optDouble(i, 0.0) ?: 0.0).let { if (it.isNaN()) 0.0 else it.coerceAtLeast(0.0) }
            val wd = (((windDirs?.optInt(i, 0) ?: 0) % 360) + 360) % 360

            result.add(
                HourlyForecastPoint(
                    timeIso = timeStr,
                    temperatureC = t,
                    relativeHumidity = hum,
                    precipitationMm = p,
                    precipitationProbability = pp,
                    condition = resolveCondition(c, p, cl),
                    cloudCoverPercent = cl,
                    windSpeedKmh = ws,
                    windDirectionDeg = wd
                )
            )
        }
        return result
    }

    fun resolveCondition(wmoCode: Int, precipitationMm: Double, cloudCoverPercent: Int): WeatherCondition {
        if (wmoCode in setOf(51, 53, 80) && precipitationMm < 0.6) {
            return when {
                cloudCoverPercent >= 65 -> WeatherCondition.CLOUDY
                cloudCoverPercent >= 25 -> WeatherCondition.PARTLY_CLOUDY
                else -> WeatherCondition.CLEAR
            }
        }
        return mapWmoCode(wmoCode)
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
