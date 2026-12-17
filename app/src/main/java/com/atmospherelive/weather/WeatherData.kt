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

data class WeatherData(
    val condition: WeatherCondition = WeatherCondition.CLEAR,
    val temperatureC: Double = 12.0,
    val relativeHumidity: Int = 50,
    val windSpeedKmh: Double = 5.0,
    val cloudCoverPercent: Int = 0,
    val precipitationMm: Double = 0.0,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val isFromCache: Boolean = false
)
