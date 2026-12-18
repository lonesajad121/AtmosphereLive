package com.atmospherelive.weather

enum class WeatherCondition {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    FOG,
    RAIN,
    HEAVY_RAIN,
    SNOW,
    HEAVY_SNOW,
    THUNDERSTORM
}

data class HourlyForecastPoint(
    val timeIso: String,
    val temperatureC: Double,
    val relativeHumidity: Int = 50,
    val precipitationMm: Double = 0.0,
    val precipitationProbability: Int = 0,
    val condition: WeatherCondition = WeatherCondition.CLEAR,
    val cloudCoverPercent: Int = 0,
    val windSpeedKmh: Double = 0.0,
    val windDirectionDeg: Int = 0
)

data class WeatherData(
    val condition: WeatherCondition = WeatherCondition.CLEAR,
    val temperatureC: Double = 12.0,
    val relativeHumidity: Int = 50,
    val windSpeedKmh: Double = 5.0,
    val cloudCoverPercent: Int = 0,
    val precipitationMm: Double = 0.0,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val isFromCache: Boolean = false,
    val windDirectionDeg: Int = 0,
    val precipitationProbability: Int = 0,
    val hourlyForecast: List<HourlyForecastPoint> = emptyList(),
    val latitude: Double = Double.NaN,
    val longitude: Double = Double.NaN
)
