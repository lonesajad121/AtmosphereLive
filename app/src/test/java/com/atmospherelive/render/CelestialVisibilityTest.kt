package com.atmospherelive.render

import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CelestialVisibilityTest {

    private val dayState = DayNightCalculator.calculate(12f)
    private val nightState = DayNightCalculator.calculate(23f)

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
                condition = WeatherCondition.RAIN,
                temperatureC = 14.0,
                windSpeedKmh = 12.0,
                cloudCoverPercent = 90,
                precipitationMm = 4.5
            )
        )
        assertFalse(HimalayanGlRenderer.shouldShowSun(dayState, autoRain))
        assertFalse(HimalayanGlRenderer.shouldShowMoon(nightState, autoRain))
    }

    @Test
    fun rainActivatesOvercastMode() {
        val rain = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 0.6f,
            cloudCoverage = 0.85f
        )
        val overcast = HimalayanGlRenderer.precipitationOvercastFactor(rain)
        assertTrue(overcast > 0.6f)
    }

    @Test
    fun heavyRainActivatesStrongerOvercastThanRain() {
        val rain = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 0.6f,
            cloudCoverage = 0.85f
        )
        val heavyRain = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 1.0f,
            cloudCoverage = 1.0f
        )
        assertTrue(
            HimalayanGlRenderer.precipitationOvercastFactor(heavyRain) >
                HimalayanGlRenderer.precipitationOvercastFactor(rain)
        )
    }

    @Test
    fun thunderstormActivatesStrongestOvercast() {
        val heavyRain = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 1.0f,
            cloudCoverage = 1.0f
        )
        val thunderstorm = WeatherRenderState(
            effectType = WeatherEffectType.THUNDERSTORM,
            rainIntensity = 1.0f,
            cloudCoverage = 1.0f
        )
        val stormOvercast = HimalayanGlRenderer.precipitationOvercastFactor(thunderstorm)
        assertEquals(1.0f, stormOvercast, 0.001f)
        assertTrue(stormOvercast > HimalayanGlRenderer.precipitationOvercastFactor(heavyRain))
    }

    @Test
    fun clearCloudyFogAndSnowDoNotActivateOvercast() {
        val clear = WeatherRenderState(effectType = WeatherEffectType.NONE, cloudCoverage = 0.1f)
        val partlyCloudy = WeatherRenderState(effectType = WeatherEffectType.CLOUDY, cloudCoverage = 0.45f)
        val fog = WeatherRenderState(effectType = WeatherEffectType.FOG, fogDensity = 0.58f, cloudCoverage = 0.6f)
        val snow = WeatherRenderState(effectType = WeatherEffectType.SNOW, snowIntensity = 0.7f, cloudCoverage = 0.8f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(clear), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(partlyCloudy), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(fog), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(snow), 0.001f)
    }

    @Test
    fun rainToClearRestoresNormalSky() {
        val rain = WeatherRenderState(
            effectType = WeatherEffectType.RAIN,
            rainIntensity = 0.7f,
            cloudCoverage = 0.9f
        )
        val clear = WeatherRenderState(
            effectType = WeatherEffectType.NONE,
            rainIntensity = 0f,
            cloudCoverage = 0.1f
        )
        assertTrue(HimalayanGlRenderer.precipitationOvercastFactor(rain) > 0.6f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(clear), 0.001f)
    }
}
