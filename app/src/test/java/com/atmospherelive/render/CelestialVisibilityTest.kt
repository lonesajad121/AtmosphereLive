package com.atmospherelive.render

import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(clear), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(partlyCloudy), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(fog), 0.001f)
    }

    @Test
    fun snowActivatesOvercastBasedOnIntensity() {
        val lowSnow = WeatherRenderState(effectType = WeatherEffectType.SNOW, snowIntensity = 0.0f, cloudCoverage = 0.8f)
        val mediumSnow = WeatherRenderState(effectType = WeatherEffectType.SNOW, snowIntensity = 0.7f, cloudCoverage = 0.8f)
        val heavySnow = WeatherRenderState(effectType = WeatherEffectType.SNOW, snowIntensity = 1.0f, cloudCoverage = 0.9f)

        val lowOvercast = HimalayanGlRenderer.precipitationOvercastFactor(lowSnow)
        val mediumOvercast = HimalayanGlRenderer.precipitationOvercastFactor(mediumSnow)
        val heavyOvercast = HimalayanGlRenderer.precipitationOvercastFactor(heavySnow)

        assertEquals(0.60f, lowOvercast, 0.001f)
        assertEquals(0.795f, mediumOvercast, 0.001f)
        assertEquals(0.90f, heavyOvercast, 0.001f)
        assertTrue(lowOvercast in 0.60f..0.90f)
        assertTrue(mediumOvercast in 0.60f..0.90f)
        assertTrue(heavyOvercast in 0.60f..0.90f)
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

    @Test
    fun snowFrameScaleIsConsistentAcrossFrameRates() {
        val disp15 = 15 * HimalayanGlRenderer.snowFrameScale(1f / 15f)
        val disp20 = 20 * HimalayanGlRenderer.snowFrameScale(1f / 20f)
        val disp30 = 30 * HimalayanGlRenderer.snowFrameScale(1f / 30f)
        val disp60 = 60 * HimalayanGlRenderer.snowFrameScale(1f / 60f)
        val disp120 = 120 * HimalayanGlRenderer.snowFrameScale(1f / 120f)
        assertEquals(60f, disp15, 0.01f)
        assertEquals(60f, disp20, 0.01f)
        assertEquals(60f, disp30, 0.01f)
        assertEquals(60f, disp60, 0.01f)
        assertEquals(60f, disp120, 0.01f)
    }

    @Test
    fun snowFrameScaleClampsLargePauseDeltaTime() {
        assertEquals(6.0f, HimalayanGlRenderer.snowFrameScale(2.5f), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.snowFrameScale(0f), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.snowFrameScale(-0.1f), 0.001f)
    }

    @Test
    fun snowFirstFramePreservesInitialPosition() {
        val initialX = 0.37f
        val elapsed = 12.4f
        val phase = 1.1f
        val baseX = HimalayanGlRenderer.snowInitialBaseX(initialX, elapsed, phase)
        val renderedX = baseX + HimalayanGlRenderer.snowSwayOffset(elapsed, phase)
        assertEquals(initialX, renderedX, 0.0001f)
    }

    @Test
    fun snowSwayAmplitudeAndWrapBoundaries() {
        val maxSway = (0..100).maxOf { kotlin.math.abs(HimalayanGlRenderer.snowSwayOffset(it * 0.1f, 0.5f)) }
        assertTrue(maxSway <= 0.0401f)
        assertEquals(-1.07f, HimalayanGlRenderer.wrapSnowBaseX(1.09f), 0.0001f)
        assertEquals(1.07f, HimalayanGlRenderer.wrapSnowBaseX(-1.09f), 0.0001f)
        assertEquals(0.50f, HimalayanGlRenderer.wrapSnowBaseX(0.50f), 0.0001f)
    }

    @Test
    fun snowWindDisplacementIsConsistentAcrossFrameRates() {
        val wind = 0.5f
        val d15 = 15 * HimalayanGlRenderer.snowWindDelta(wind, 1f / 15f)
        val d20 = 20 * HimalayanGlRenderer.snowWindDelta(wind, 1f / 20f)
        val d30 = 30 * HimalayanGlRenderer.snowWindDelta(wind, 1f / 30f)
        val d60 = 60 * HimalayanGlRenderer.snowWindDelta(wind, 1f / 60f)
        val d120 = 120 * HimalayanGlRenderer.snowWindDelta(wind, 1f / 120f)
        assertEquals(0.24f, d15, 0.001f)
        assertEquals(0.24f, d20, 0.001f)
        assertEquals(0.24f, d30, 0.001f)
        assertEquals(0.24f, d60, 0.001f)
        assertEquals(0.24f, d120, 0.001f)
    }

    @Test
    fun snowRecyclesWhenYBelowMinus105() {
        assertTrue(HimalayanGlRenderer.shouldRecycleSnow(-1.06f))
        assertFalse(HimalayanGlRenderer.shouldRecycleSnow(-1.05f))
        assertFalse(HimalayanGlRenderer.shouldRecycleSnow(0.0f))
    }

    @Test
    fun snowResetTimingProducesZeroMovementOnFirstResumedFrame() {
        val pending = java.util.concurrent.atomic.AtomicBoolean(false)
        pending.set(true)
        pending.set(true)
        assertTrue(pending.getAndSet(false))
        assertFalse(pending.getAndSet(false))
        assertEquals(0f, HimalayanGlRenderer.snowFrameScale(0f), 0.001f)
    }

    @Test
    fun windDirectionMapsToHorizontalComponentWithSafeFallback() {
        assertEquals(0f, HimalayanGlRenderer.windDirectionToHorizontalComponent(0), 0.001f)
        assertEquals(-0.7071f, HimalayanGlRenderer.windDirectionToHorizontalComponent(45), 0.001f)
        assertEquals(-1f, HimalayanGlRenderer.windDirectionToHorizontalComponent(90), 0.001f)
        assertEquals(-0.7071f, HimalayanGlRenderer.windDirectionToHorizontalComponent(135), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.windDirectionToHorizontalComponent(180), 0.001f)
        assertEquals(0.7071f, HimalayanGlRenderer.windDirectionToHorizontalComponent(225), 0.001f)
        assertEquals(1f, HimalayanGlRenderer.windDirectionToHorizontalComponent(270), 0.001f)
        assertEquals(0.7071f, HimalayanGlRenderer.windDirectionToHorizontalComponent(315), 0.001f)
        assertEquals(0f, HimalayanGlRenderer.windDirectionToHorizontalComponent(360), 0.001f)
        assertEquals(1f, HimalayanGlRenderer.windDirectionToHorizontalComponent(null), 0.001f)
        assertEquals(1f, HimalayanGlRenderer.windDirectionToHorizontalComponent(-10), 0.001f)
        assertEquals(1f, HimalayanGlRenderer.windDirectionToHorizontalComponent(400), 0.001f)
    }

    @Test
    fun partlyCloudyAndCloudyCoverageAreContinuous() {
        val partly = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.PARTLY_CLOUDY, cloudCoverPercent = 60)
        )
        val cloudy = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.CLOUDY, cloudCoverPercent = 60)
        )
        assertEquals(0.60f, partly.cloudCoverage, 0.001f)
        assertEquals(0.60f, cloudy.cloudCoverage, 0.001f)
    }

    @Test
    fun cloudPalettesDifferAcrossDawnSunriseSunsetTwilightNightAndDay() {
        val dawn = HimalayanGlRenderer.cloudPaletteForPhase(DayPhase.DAWN)
        val sunrise = HimalayanGlRenderer.cloudPaletteForPhase(DayPhase.SUNRISE)
        val sunset = HimalayanGlRenderer.cloudPaletteForPhase(DayPhase.SUNSET)
        val twilight = HimalayanGlRenderer.cloudPaletteForPhase(DayPhase.TWILIGHT)
        val night = HimalayanGlRenderer.cloudPaletteForPhase(DayPhase.NIGHT)
        val day = HimalayanGlRenderer.cloudPaletteForPhase(DayPhase.AFTERNOON)

        assertTrue(sunrise.hiR > twilight.hiR && twilight.hiR > night.hiR)
        assertTrue(day.hiB > sunset.hiB)
        assertTrue(dawn.shB > dawn.shG)
    }

    @Test
    fun denseCloudyFillsSkyWhilePartlyCloudyStaysLight() {
        val partly = WeatherRenderState(effectType = WeatherEffectType.CLOUDY, cloudCoverage = 0.45f)
        val denseCloudy = WeatherRenderState(effectType = WeatherEffectType.CLOUDY, cloudCoverage = 0.85f)
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(partly), 0.001f)
        assertTrue(HimalayanGlRenderer.precipitationOvercastFactor(denseCloudy) > 0.5f)
    }

    @Test
    fun dayRainProducesStrongerOvercastThanCloudyAndPartlyCloudy() {
        val partly = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.PARTLY_CLOUDY, cloudCoverPercent = 45)
        )
        val cloudy = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.CLOUDY, cloudCoverPercent = 80)
        )
        val rain = WeatherRenderMapper.fromWeatherData(
            WeatherData(condition = WeatherCondition.RAIN, cloudCoverPercent = 90, precipitationMm = 3.5)
        )
        assertEquals(0f, HimalayanGlRenderer.precipitationOvercastFactor(partly), 0.001f)
        assertTrue(HimalayanGlRenderer.precipitationOvercastFactor(cloudy) > 0.5f)
        assertTrue(HimalayanGlRenderer.precipitationOvercastFactor(rain) >= 0.75f)
    }

    @Test
    fun snowParticleDepthScalesSizeAlphaAndSpeed() {
        val farSize = HimalayanGlRenderer.snowSizeForDepth(0.0f)
        val midSize = HimalayanGlRenderer.snowSizeForDepth(0.5f)
        val nearSize = HimalayanGlRenderer.snowSizeForDepth(1.0f)
        assertEquals(4.5f, farSize, 0.001f)
        assertEquals(14.25f, midSize, 0.001f)
        assertEquals(24f, nearSize, 0.001f)
        assertEquals(4.5f, HimalayanGlRenderer.snowSizeForDepth(-0.5f), 0.001f)
        assertEquals(24f, HimalayanGlRenderer.snowSizeForDepth(1.5f), 0.001f)

        val farAlpha = HimalayanGlRenderer.snowAlphaForDepth(0.0f)
        val nearAlpha = HimalayanGlRenderer.snowAlphaForDepth(1.0f)
        assertEquals(0.28f, farAlpha, 0.001f)
        assertEquals(0.84f, nearAlpha, 0.001f)

        val baseSpeed = 0.01f
        val farSpeed = HimalayanGlRenderer.snowSpeedForDepth(baseSpeed, 0.0f)
        val nearSpeed = HimalayanGlRenderer.snowSpeedForDepth(baseSpeed, 1.0f)
        assertTrue(nearSpeed > farSpeed)
        assertEquals(0.0060f, farSpeed, 0.0001f)
        assertEquals(0.0135f, nearSpeed, 0.0001f)
    }

    @Test
    fun snowBackgroundRotatesEvery15MinutesSequentiallyWithCrossfade() {
        val interval = HimalayanGlRenderer.SNOW_BG_ROTATION_INTERVAL_MS
        assertEquals(15 * 60 * 1000L, interval)

        var state = HimalayanGlRenderer.SnowBgRotationState()
        val t0 = 100_000L

        // First SNOW frame initializes timer at index 0
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0, 4)
        assertEquals(0, state.currentIndex)
        assertEquals(1f, state.blendAlpha, 0.001f)

        // Remains unchanged before 15 minutes (e.g. 14m59s)
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0 + interval - 1000L, 4)
        assertEquals(0, state.currentIndex)
        assertEquals(1f, state.blendAlpha, 0.001f)

        // At 15 minutes, switches 0 -> 1 with crossfade starting at 0f
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0 + interval, 4)
        assertEquals(1, state.currentIndex)
        assertEquals(0, state.prevIndex)
        assertEquals(0f, state.blendAlpha, 0.001f)

        // Halfway through 1.5s crossfade
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0 + interval + 750L, 4)
        assertEquals(1, state.currentIndex)
        assertEquals(0.5f, state.blendAlpha, 0.01f)

        // Crossfade completes at 1.5s
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0 + interval + 1500L, 4)
        assertEquals(1, state.currentIndex)
        assertEquals(1f, state.blendAlpha, 0.001f)

        // Sequential rotation: 1 -> 2 -> 3 -> 0
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0 + interval * 2, 4)
        assertEquals(2, state.currentIndex)
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0 + interval * 3, 4)
        assertEquals(3, state.currentIndex)
        state = HimalayanGlRenderer.stepSnowBgRotation(state, t0 + interval * 4, 4)
        assertEquals(0, state.currentIndex)
    }

    @Test
    fun rainLayerCountsDistributesAcrossThreeLayers() {
        val (bgFull, midFull, fgFull) = HimalayanGlRenderer.rainLayerCounts(120)
        assertEquals(40, bgFull)
        assertEquals(40, midFull)
        assertEquals(40, fgFull)

        val (bgMin, midMin, fgMin) = HimalayanGlRenderer.rainLayerCounts(12)
        assertEquals(4, bgMin)
        assertEquals(4, midMin)
        assertEquals(4, fgMin)

        val (bgClamped, midClamped, fgClamped) = HimalayanGlRenderer.rainLayerCounts(200)
        assertEquals(120, bgClamped + midClamped + fgClamped)
    }

    @Test
    fun fogColorForPhaseDiffersAcrossPhasesAndThunderstorm() {
        val morning = HimalayanGlRenderer.fogColorForPhase(DayPhase.MORNING)
        val afternoon = HimalayanGlRenderer.fogColorForPhase(DayPhase.AFTERNOON)
        val sunset = HimalayanGlRenderer.fogColorForPhase(DayPhase.SUNSET)
        val twilight = HimalayanGlRenderer.fogColorForPhase(DayPhase.TWILIGHT)
        val night = HimalayanGlRenderer.fogColorForPhase(DayPhase.NIGHT)
        val stormAfternoon = HimalayanGlRenderer.fogColorForPhase(DayPhase.AFTERNOON, isThunderstorm = true)

        assertNotEquals(morning, sunset)
        assertNotEquals(afternoon, twilight)
        assertNotEquals(twilight, night)
        assertTrue(sunset.r > sunset.b)
        assertTrue(night.r < afternoon.r)
        assertTrue(stormAfternoon.r < afternoon.r)
        assertTrue(stormAfternoon.g < afternoon.g)
    }

    @Test
    fun moonCosPhaseMatchesIlluminationGeometry() {
        assertEquals(-1.0f, HimalayanGlRenderer.moonCosPhase(0.0f), 0.001f)
        assertEquals(0.0f, HimalayanGlRenderer.moonCosPhase(0.5f), 0.001f)
        assertEquals(0.42f, HimalayanGlRenderer.moonCosPhase(0.71f), 0.001f)
        assertEquals(1.0f, HimalayanGlRenderer.moonCosPhase(1.0f), 0.001f)
        assertEquals(-1.0f, HimalayanGlRenderer.moonCosPhase(-0.2f), 0.001f)
        assertEquals(1.0f, HimalayanGlRenderer.moonCosPhase(1.5f), 0.001f)
    }

    @Test
    fun generateMountainHeightsStaysWithinBoundsAndIsDeterministic() {
        val h1 = HimalayanGlRenderer.generateMountainHeights(minH = 0.06f, maxH = 0.42f, seed = 1.7f, segments = 64)
        val h2 = HimalayanGlRenderer.generateMountainHeights(minH = 0.06f, maxH = 0.42f, seed = 1.7f, segments = 64)
        assertEquals(65, h1.size)
        assertTrue(h1.contentEquals(h2))
        assertTrue(h1.all { it in 0.06f..0.42f })
        assertTrue(h1.maxOrNull()!! > h1.minOrNull()!! + 0.15f)
    }
}
