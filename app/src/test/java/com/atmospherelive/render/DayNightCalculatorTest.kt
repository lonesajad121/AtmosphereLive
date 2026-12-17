package com.atmospherelive.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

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

    @Test
    fun kupwara_december17_1805_ist_isNight() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(2026, Calendar.DECEMBER, 17, 18, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val state = DayNightCalculator.calculate(34.52, 74.26, cal.timeInMillis)
        assertEquals(DayPhase.NIGHT, state.phase)
        assertFalse(state.sunVisible)
        assertEquals(1.0f, state.starAlpha, 0.001f)
    }

    @Test
    fun kupwara_december17_daytime_showsSun() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(2026, Calendar.DECEMBER, 17, 12, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val state = DayNightCalculator.calculate(34.52, 74.26, cal.timeInMillis)
        assertTrue(state.sunVisible)
        assertEquals(0.0f, state.starAlpha, 0.001f)
    }

    @Test
    fun london_june21_daytimeAndNighttime() {
        val dayCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.JUNE, 21, 13, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayState = DayNightCalculator.calculate(51.5074, -0.1278, dayCal.timeInMillis)
        assertTrue(dayState.sunVisible)
        assertEquals(DayPhase.AFTERNOON, dayState.phase)

        val nightCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.JUNE, 21, 23, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nightState = DayNightCalculator.calculate(51.5074, -0.1278, nightCal.timeInMillis)
        assertFalse(nightState.sunVisible)
    }

    @Test
    fun classifyPhaseByAltitude_handlesBoundaries() {
        assertEquals(DayPhase.NIGHT, DayNightCalculator.classifyPhaseByAltitude(-6.1, isAfternoon = true))
        assertEquals(DayPhase.TWILIGHT, DayNightCalculator.classifyPhaseByAltitude(-3.0, isAfternoon = true))
        assertEquals(DayPhase.DAWN, DayNightCalculator.classifyPhaseByAltitude(-3.0, isAfternoon = false))
        assertEquals(DayPhase.SUNSET, DayNightCalculator.classifyPhaseByAltitude(1.0, isAfternoon = true))
        assertEquals(DayPhase.SUNRISE, DayNightCalculator.classifyPhaseByAltitude(1.0, isAfternoon = false))
        assertEquals(DayPhase.GOLDEN_HOUR, DayNightCalculator.classifyPhaseByAltitude(8.0, isAfternoon = true))
        assertEquals(DayPhase.AFTERNOON, DayNightCalculator.classifyPhaseByAltitude(15.0, isAfternoon = true))
        assertEquals(DayPhase.MORNING, DayNightCalculator.classifyPhaseByAltitude(15.0, isAfternoon = false))
    }
}
