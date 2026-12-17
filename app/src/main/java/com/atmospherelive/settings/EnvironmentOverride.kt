package com.atmospherelive.settings

import com.atmospherelive.render.DayNightCalculator
import com.atmospherelive.render.DayNightState
import com.atmospherelive.render.WeatherRenderMapper
import com.atmospherelive.render.WeatherRenderState
import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData

enum class EnvironmentMode {
    AUTOMATIC,
    MANUAL,
    CUSTOM
}

enum class ManualTimeOfDay(val representativeHour: Float) {
    DAWN(5.0f),
    MORNING(9.5f),
    DAY(13.5f),
    EVENING(18.25f),
    TWILIGHT(19.75f),
    NIGHT(23.0f)
}

enum class ManualWeatherType(
    val weatherCondition: WeatherCondition,
    val cloudCoverPercent: Int,
    val precipitationMm: Double,
    val windSpeedKmh: Double
) {
    CLEAR(WeatherCondition.CLEAR, 5, 0.0, 5.0),
    CLOUDY(WeatherCondition.CLOUDY, 85, 0.0, 12.0),
    RAIN(WeatherCondition.RAIN, 90, 3.5, 18.0),
    SNOW(WeatherCondition.SNOW, 85, 2.5, 10.0),
    FOG(WeatherCondition.FOG, 75, 0.0, 4.0),
    THUNDERSTORM(WeatherCondition.THUNDERSTORM, 100, 8.0, 30.0)
}

data class EnvironmentOverride(
    val mode: EnvironmentMode = EnvironmentMode.AUTOMATIC,
    val timeOfDay: ManualTimeOfDay = ManualTimeOfDay.DAY,
    val weatherType: ManualWeatherType = ManualWeatherType.CLEAR
)

object EnvironmentStateResolver {

    fun resolveDayNight(
        override: EnvironmentOverride,
        latitude: Double,
        longitude: Double,
        timeMillis: Long
    ): DayNightState {
        return if (override.mode == EnvironmentMode.AUTOMATIC) {
            DayNightCalculator.calculate(latitude, longitude, timeMillis)
        } else {
            DayNightCalculator.calculate(override.timeOfDay.representativeHour)
        }
    }

    fun resolveWeather(
        override: EnvironmentOverride,
        realWeather: WeatherData
    ): WeatherRenderState {
        return if (override.mode == EnvironmentMode.AUTOMATIC) {
            WeatherRenderMapper.fromWeatherData(realWeather)
        } else {
            val synthetic = WeatherData(
                condition = override.weatherType.weatherCondition,
                cloudCoverPercent = override.weatherType.cloudCoverPercent,
                precipitationMm = override.weatherType.precipitationMm,
                windSpeedKmh = override.weatherType.windSpeedKmh,
                isFromCache = false
            )
            WeatherRenderMapper.fromWeatherData(synthetic)
        }
    }
}
