package com.atmospherelive.render

import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CelestialVisibilityTest {

    private val dayState = DayNightCalculator.fromHour(12f)
    private val nightState = DayNightCalculator.fromHour(23f)

    @Test
    fun dayRainHidesSun() {
        val rainWeather = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 0.6f,
            cloudCoverage = 0.9f,
            sunDimFactor = 0.65f
        )
        assertFalse(HimalayanGlRenderer.shouldShowSun(dayState, rainWeather))
    }

    @Test
    fun nightRainHidesMoon() {
        val rainWeather = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 0.6f,
            cloudCoverage = 0.9f,
            sunDimFactor = 0.65f
        )
        assertFalse(HimalayanGlRenderer.shouldShowMoon(nightState, rainWeather))
    }

    @Test
    fun dayClearShowsSun() {
        val clearWeather = WeatherRenderState(
            effectType = WeatherEffectType.NONE,
            rainIntensity = 0f,
            cloudCoverage = 0.1f,
            sunDimFactor = 0f
        )
        assertTrue(HimalayanGlRenderer.shouldShowSun(dayState, clearWeather))
    }

    @Test
    fun nightClearShowsMoon() {
        val clearWeather = WeatherRenderState(
            effectType = WeatherEffectType.NONE,
            rainIntensity = 0f,
            cloudCoverage = 0.1f,
            sunDimFactor = 0f
        )
        assertTrue(HimalayanGlRenderer.shouldShowMoon(nightState, clearWeather))
    }

    @Test
    fun returningFromRainToClearRestoresCelestialObjects() {
        val rainWeather = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 0.7f,
            cloudCoverage = 0.8f
        )
        val clearWeather = WeatherRenderState(
            effectType = WeatherEffectType.NONE,
            rainIntensity = 0f,
            cloudCoverage = 0.1f
        )

        assertFalse(HimalayanGlRenderer.shouldShowSun(dayState, rainWeather))
        assertFalse(HimalayanGlRenderer.shouldShowMoon(nightState, rainWeather))

        assertTrue(HimalayanGlRenderer.shouldShowSun(dayState, clearWeather))
        assertTrue(HimalayanGlRenderer.shouldShowMoon(nightState, clearWeather))
    }

    @Test
    fun automaticWeatherMapperRainHidesSunAndMoon() {
        val autoRain = WeatherRenderMapper.fromWeatherData(
            WeatherData(
                temperatureC = 14.0,
                condition = WeatherCondition.RAIN,
                cloudCoverPercent = 90,
                precipitationMm = 4.5,
                windSpeedKmh = 12.0,
                isDay = true,
                timestampEpochSec = 0L
            )
        )
        assertFalse(HimalayanGlRenderer.shouldShowSun(dayState, autoRain))
        assertFalse(HimalayanGlRenderer.shouldShowMoon(nightState, autoRain))
    }
}
