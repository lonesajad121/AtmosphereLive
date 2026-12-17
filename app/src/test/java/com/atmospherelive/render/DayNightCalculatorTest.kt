package com.atmospherelive.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayNightCalculatorTest {

    @Test
    fun classifyPhase_coversAllEightPhases() {
        assertEquals(DayPhase.DAWN, DayNightCalculator.classifyPhase(5.0f))
        assertEquals(DayPhase.SUNRISE, DayNightCalculator.classifyPhase(6.0f))
        assertEquals(DayPhase.MORNING, DayNightCalculator.classifyPhase(9.5f))
        assertEquals(DayPhase.AFTERNOON, DayNightCalculator.classifyPhase(14.0f))
        assertEquals(DayPhase.GOLDEN_HOUR, DayNightCalculator.classifyPhase(17.0f))
        assertEquals(DayPhase.SUNSET, DayNightCalculator.classifyPhase(18.5f))
        assertEquals(DayPhase.TWILIGHT, DayNightCalculator.classifyPhase(19.75f))
        assertEquals(DayPhase.NIGHT, DayNightCalculator.classifyPhase(23.0f))
    }

    @Test
    fun calculate_daytimeShowsSunAndHidesMoonAndStars() {
        val state = DayNightCalculator.calculate(12.5f)
        assertTrue(state.sunVisible)
        assertFalse(state.moonVisible)
        assertEquals(0.0f, state.starAlpha, 0.001f)
    }

    @Test
    fun calculate_nighttimeShowsMoonAndStarsAndHidesSun() {
        val state = DayNightCalculator.calculate(23.0f)
        assertFalse(state.sunVisible)
        assertTrue(state.moonVisible)
        assertEquals(1.0f, state.starAlpha, 0.001f)
    }
}
