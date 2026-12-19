package com.atmospherelive.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OpenMeteoParserTest {

    @Test
    fun parseCurrentWeather_parsesValidResponse() {
        val json = """
            {
              "current": {
                "temperature_2m": 14.5,
                "relative_humidity_2m": 62,
                "precipitation": 1.2,
                "weather_code": 61,
                "cloud_cover": 85,
                "wind_speed_10m": 18.4
              }
            }
        """.trimIndent()

        val result = OpenMeteoParser.parseCurrentWeather(json)
        assertNotNull(result)
        assertEquals(WeatherCondition.RAIN, result?.condition)
        assertEquals(14.5, result?.temperatureC ?: 0.0, 0.01)
        assertEquals(62, result?.relativeHumidity)
        assertEquals(85, result?.cloudCoverPercent)
        assertEquals(18.4, result?.windSpeedKmh ?: 0.0, 0.01)
        assertEquals(1.2, result?.precipitationMm ?: 0.0, 0.01)
    }

    @Test
    fun parseCurrentWeather_returnsNullForInvalidOrIncompleteJson() {
        assertNull(OpenMeteoParser.parseCurrentWeather(""))
        assertNull(OpenMeteoParser.parseCurrentWeather("{bad json"))
        assertNull(OpenMeteoParser.parseCurrentWeather("""{"current": {"temperature_2m": 10.0}}"""))
    }

    @Test
    fun mapWmoCode_mapsKeyConditionsAccurately() {
        assertEquals(WeatherCondition.CLEAR, OpenMeteoParser.mapWmoCode(0))
        assertEquals(WeatherCondition.FOG, OpenMeteoParser.mapWmoCode(45))
        assertEquals(WeatherCondition.HEAVY_RAIN, OpenMeteoParser.mapWmoCode(65))
        assertEquals(WeatherCondition.SNOW, OpenMeteoParser.mapWmoCode(73))
        assertEquals(WeatherCondition.THUNDERSTORM, OpenMeteoParser.mapWmoCode(95))
        assertEquals(WeatherCondition.CLEAR, OpenMeteoParser.mapWmoCode(999))
    }

    @Test
    fun resolveCondition_filtersLightDrizzleBelowThreshold() {
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoParser.resolveCondition(80, 0.4, 90))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, OpenMeteoParser.resolveCondition(51, 0.1, 45))
        assertEquals(WeatherCondition.RAIN, OpenMeteoParser.resolveCondition(80, 0.8, 90))
        assertEquals(WeatherCondition.RAIN, OpenMeteoParser.resolveCondition(61, 0.4, 90))
    }
}
