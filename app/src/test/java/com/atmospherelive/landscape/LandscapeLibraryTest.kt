package com.atmospherelive.landscape

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeLibraryTest {

    @Test
    fun categoryRecognitionMatchesAllSevenFolders() {
        assertEquals(LandscapeCategory.DAY, LandscapeCategory.fromFolderName("Day"))
        assertEquals(LandscapeCategory.FOG, LandscapeCategory.fromFolderName("Fog"))
        assertEquals(LandscapeCategory.NIGHT, LandscapeCategory.fromFolderName("Night"))
        assertEquals(LandscapeCategory.RAIN, LandscapeCategory.fromFolderName("Rain"))
        assertEquals(LandscapeCategory.SNOW, LandscapeCategory.fromFolderName("Snow"))
        assertEquals(LandscapeCategory.SUNRISE, LandscapeCategory.fromFolderName("Sunrise"))
        assertEquals(LandscapeCategory.SUNSET, LandscapeCategory.fromFolderName("Sunset"))
        assertEquals(LandscapeCategory.SNOW, LandscapeCategory.fromFolderName("snow"))
        assertNull(LandscapeCategory.fromFolderName("Unknown"))
    }

    @Test
    fun supportedImageNameFiltersValidExtensions() {
        assertTrue(LandscapeLibraryManager.isSupportedImageName("mountain.jpg"))
        assertTrue(LandscapeLibraryManager.isSupportedImageName("lake.JPEG"))
        assertTrue(LandscapeLibraryManager.isSupportedImageName("snow.png"))
        assertTrue(LandscapeLibraryManager.isSupportedImageName("ridge.webp"))
        assertFalse(LandscapeLibraryManager.isSupportedImageName("notes.txt"))
        assertFalse(LandscapeLibraryManager.isSupportedImageName("noext"))
    }

    @Test
    fun computeInSampleSizeDownsamplesLargeImages() {
        assertEquals(1, LandscapeLibraryManager.computeInSampleSize(1080, 1920, 1440, 1440))
        assertEquals(2, LandscapeLibraryManager.computeInSampleSize(4000, 3000, 1440, 1440))
    }

    @Test
    fun diffLibraryItemsDetectsAddedRemovedAndUnchanged() {
        val itemA = LandscapeItem(id = "saf:a", name = "a.jpg", category = LandscapeCategory.DAY)
        val itemB = LandscapeItem(id = "saf:b", name = "b.jpg", category = LandscapeCategory.SNOW)
        val itemC = LandscapeItem(id = "saf:c", name = "c.webp", category = LandscapeCategory.NIGHT)

        val (added, removed, unchanged) = LandscapeLibraryManager.diffLibraryItems(
            previous = listOf(itemA, itemB),
            current = listOf(itemB, itemC)
        )
        assertEquals(listOf(itemC), added)
        assertEquals(listOf(itemA), removed)
        assertEquals(listOf(itemB), unchanged)
    }

    @Test
    fun selectCategoryForWeatherMatchesConditionsAndTimeOfDay() {
        val clear = com.atmospherelive.weather.WeatherData(condition = com.atmospherelive.weather.WeatherCondition.CLEAR)
        val fog = com.atmospherelive.weather.WeatherData(condition = com.atmospherelive.weather.WeatherCondition.FOG)
        val rain = com.atmospherelive.weather.WeatherData(condition = com.atmospherelive.weather.WeatherCondition.RAIN)
        val snow = com.atmospherelive.weather.WeatherData(condition = com.atmospherelive.weather.WeatherCondition.SNOW)
        val overcast = com.atmospherelive.weather.WeatherData(
            condition = com.atmospherelive.weather.WeatherCondition.CLOUDY,
            cloudCoverPercent = 90
        )

        assertEquals(LandscapeCategory.DAY, LandscapeLibraryManager.selectCategoryForWeather(clear, com.atmospherelive.render.DayPhase.AFTERNOON))
        assertEquals(LandscapeCategory.FOG, LandscapeLibraryManager.selectCategoryForWeather(fog, com.atmospherelive.render.DayPhase.AFTERNOON))
        assertEquals(LandscapeCategory.RAIN, LandscapeLibraryManager.selectCategoryForWeather(rain, com.atmospherelive.render.DayPhase.AFTERNOON))
        assertEquals(LandscapeCategory.SNOW, LandscapeLibraryManager.selectCategoryForWeather(snow, com.atmospherelive.render.DayPhase.AFTERNOON))
        assertEquals(LandscapeCategory.NIGHT, LandscapeLibraryManager.selectCategoryForWeather(clear, com.atmospherelive.render.DayPhase.NIGHT))
        assertEquals(LandscapeCategory.SUNRISE, LandscapeLibraryManager.selectCategoryForWeather(clear, com.atmospherelive.render.DayPhase.SUNRISE))
        assertEquals(LandscapeCategory.SUNSET, LandscapeLibraryManager.selectCategoryForWeather(clear, com.atmospherelive.render.DayPhase.SUNSET))
        assertEquals(LandscapeCategory.FOG, LandscapeLibraryManager.selectCategoryForWeather(overcast, com.atmospherelive.render.DayPhase.AFTERNOON))
    }

    @Test
    fun resolveActiveLandscapeItemPreservesManualSelectionAndFallsBackSafely() {
        val dayItem = LandscapeItem(id = "asset:day", name = "day.webp", category = LandscapeCategory.DAY)
        val rainItem = LandscapeItem(id = "asset:rain", name = "rain.webp", category = LandscapeCategory.RAIN)
        val state = LandscapeLibraryState(
            itemsByCategory = mapOf(
                LandscapeCategory.DAY to listOf(dayItem),
                LandscapeCategory.RAIN to listOf(rainItem)
            ),
            activeLandscapeId = "asset:day"
        )
        val rainWeather = com.atmospherelive.weather.WeatherData(condition = com.atmospherelive.weather.WeatherCondition.RAIN)
        assertEquals(dayItem, LandscapeLibraryManager.resolveActiveLandscapeItem(state, rainWeather, com.atmospherelive.render.DayPhase.AFTERNOON))

        val autoState = state.copy(activeLandscapeId = null)
        assertEquals(rainItem, LandscapeLibraryManager.resolveActiveLandscapeItem(autoState, rainWeather, com.atmospherelive.render.DayPhase.AFTERNOON))
    }
}
