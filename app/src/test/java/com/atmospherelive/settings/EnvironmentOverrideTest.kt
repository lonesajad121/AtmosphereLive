package com.atmospherelive.settings

import com.atmospherelive.render.DayPhase
import com.atmospherelive.render.WeatherEffectType
import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class EnvironmentOverrideTest {

    @Test
    fun automaticMode_usesRealAstronomicalAndWeatherState() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(2026, Calendar.DECEMBER, 17, 18, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val auto = EnvironmentOverride(mode = EnvironmentMode.AUTOMATIC)
        val dayNight = EnvironmentStateResolver.resolveDayNight(auto, 34.52, 74.26, cal.timeInMillis)
        assertEquals(DayPhase.NIGHT, dayNight.phase)
        assertFalse(dayNight.sunVisible)

        val realWeather = WeatherData(condition = WeatherCondition.FOG, cloudCoverPercent = 70)
        val renderWeather = EnvironmentStateResolver.resolveWeather(auto, realWeather)
        assertEquals(WeatherEffectType.FOG, renderWeather.effectType)
    }

    @Test
    fun manualCombinations_workIndependentlyOfRealWeatherAndTime() {
        val nightRain = EnvironmentOverride(
            mode = EnvironmentMode.CUSTOM,
            timeOfDay = ManualTimeOfDay.NIGHT,
            weatherType = ManualWeatherType.RAIN
        )
        val realDayClear = WeatherData(condition = WeatherCondition.CLEAR, cloudCoverPercent = 0)

        val dayNight = EnvironmentStateResolver.resolveDayNight(nightRain, 34.52, 74.26, System.currentTimeMillis())
        val renderWeather = EnvironmentStateResolver.resolveWeather(nightRain, realDayClear)

        assertEquals(DayPhase.NIGHT, dayNight.phase)
        assertFalse(dayNight.sunVisible)
        assertEquals(WeatherEffectType.RAIN, renderWeather.effectType)
        assertTrue(renderWeather.rainIntensity > 0.4f)
    }

    @Test
    fun returningToAutomatic_restoresRealEnvironment() {
        val realWeather = WeatherData(condition = WeatherCondition.SNOW, precipitationMm = 2.0, cloudCoverPercent = 90)
        val manual = EnvironmentOverride(EnvironmentMode.MANUAL, ManualTimeOfDay.DAY, ManualWeatherType.CLEAR)
        assertEquals(WeatherEffectType.NONE, EnvironmentStateResolver.resolveWeather(manual, realWeather).effectType)

        val auto = manual.copy(mode = EnvironmentMode.AUTOMATIC)
        assertEquals(WeatherEffectType.SNOW, EnvironmentStateResolver.resolveWeather(auto, realWeather).effectType)
    }
}
