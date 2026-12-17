package com.atmospherelive.render

import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherRenderMapperTest {

    @Test
    fun fromWeatherData_handlesNullSafely() {
        val state = WeatherRenderMapper.fromWeatherData(null)
        assertEquals(WeatherEffectType.NONE, state.effectType)
        assertEquals(0f, state.rainIntensity, 0.001f)
        assertEquals(0f, state.snowIntensity, 0.001f)
    }

    @Test
    fun fromWeatherData_mapsRainAndSnowIntensities() {
        val lightRain = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.RAIN, precipitationMm = 1.0, cloudCoverPercent = 80, windSpeedKmh = 15.0)
        )
        val heavyRain = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.HEAVY_RAIN, precipitationMm = 10.0, cloudCoverPercent = 100, windSpeedKmh = 30.0)
        )
        assertTrue(heavyRain.rainIntensity > lightRain.rainIntensity)
        assertEquals(0f, lightRain.snowIntensity, 0.001f)

        val snow = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.SNOW, precipitationMm = 2.0, cloudCoverPercent = 90, windSpeedKmh = 10.0)
        )
        assertEquals(WeatherEffectType.SNOW, snow.effectType)
        assertTrue(snow.snowIntensity > 0.3f)
        assertEquals(0f, snow.rainIntensity, 0.001f)
    }

    @Test
    fun fromWeatherData_mapsFogCloudAndWind() {
        val fog = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.FOG, cloudCoverPercent = 60, windSpeedKmh = 5.0)
        )
        assertEquals(WeatherEffectType.FOG, fog.effectType)
        assertTrue(fog.fogDensity > 0.5f)
        assertTrue(fog.sunDimFactor > 0.4f)
    }

    @Test
    fun fromWeatherData_clearWeatherWithNonZeroPrecipDoesNotShowRain() {
        val clear = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.CLEAR, precipitationMm = 2.5, cloudCoverPercent = 5)
        )
        assertEquals(WeatherEffectType.NONE, clear.effectType)
        assertEquals(0f, clear.rainIntensity, 0.001f)
    }
}
