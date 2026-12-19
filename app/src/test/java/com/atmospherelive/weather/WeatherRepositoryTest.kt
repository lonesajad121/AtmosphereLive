package com.atmospherelive.weather

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherRepositoryTest {

    private class InMemoryCache(initial: WeatherData) : WeatherCache {
        var stored: WeatherData = initial
        override fun saveWeather(weather: WeatherData) {
            stored = weather
        }
        override fun getCachedWeather(): WeatherData = stored
    }

    @Test
    fun refreshWeather_fallsBackToCacheWhenOffline() = runTest {
        val cached = WeatherData(condition = WeatherCondition.FOG, temperatureC = 4.0, isFromCache = true)
        val cache = InMemoryCache(cached)
        val repo = WeatherRepository(cache) { _, _ -> null }

        val result = repo.refreshWeather(34.0837, 74.7973)
        assertTrue(result.isFromCache)
        assertEquals(WeatherCondition.FOG, result.condition)
        assertEquals(4.0, result.temperatureC, 0.01)
    }

    @Test
    fun refreshWeather_cachesAndReturnsFreshDataOnSuccess() = runTest {
        val cache = InMemoryCache(WeatherData(isFromCache = true))
        val json = """{"current":{"temperature_2m":22.0,"weather_code":0,"cloud_cover":10}}"""
        val repo = WeatherRepository(cache) { _, _ -> json }

        val result = repo.refreshWeather(34.0837, 74.7973)
        assertFalse(result.isFromCache)
        assertEquals(WeatherCondition.CLEAR, result.condition)
        assertEquals(22.0, result.temperatureC, 0.01)
        assertEquals(22.0, cache.stored.temperatureC, 0.01)
    }

    @Test
    fun refreshWeather_ignoresInvalidCoordinatesAndReturnsCache() = runTest {
        val cached = WeatherData(condition = WeatherCondition.CLOUDY, temperatureC = 10.0, isFromCache = true)
        val cache = InMemoryCache(cached)
        var fetcherCalled = false
        val repo = WeatherRepository(cache) { _, _ ->
            fetcherCalled = true
            null
        }

        val result = repo.refreshWeather(999.0, 999.0)
        assertFalse(fetcherCalled)
        assertTrue(result.isFromCache)
        assertEquals(WeatherCondition.CLOUDY, result.condition)
    }

    @Test
    fun refreshWeather_returnsCachedDataOnNetworkException() = runTest {
        val cached = WeatherData(condition = WeatherCondition.RAIN, temperatureC = 8.0, isFromCache = true)
        val cache = InMemoryCache(cached)
        val repo = WeatherRepository(cache) { _, _ ->
            throw java.io.IOException("Network unreachable")
        }

        val result = repo.refreshWeather(34.0837, 74.7973)
        assertTrue(result.isFromCache)
        assertEquals(WeatherCondition.RAIN, result.condition)
    }

    @Test
    fun buildOpenMeteoUrl_includesTimezoneAutoAndCoordinates() {
        val url = WeatherRepository.buildOpenMeteoUrl(34.4671, 74.2865)
        assertTrue(url.contains("latitude=34.4671"))
        assertTrue(url.contains("longitude=74.2865"))
        assertTrue(url.contains("timezone=auto"))
        assertTrue(url.contains("forecast_days=1"))
    }
}
