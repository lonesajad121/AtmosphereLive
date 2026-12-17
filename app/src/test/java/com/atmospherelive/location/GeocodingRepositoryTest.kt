package com.atmospherelive.location

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeocodingRepositoryTest {

    @Test
    fun searchPlaces_parsesMultipleMatchingPlaces() = runTest {
        val json = """
            {
              "results": [
                {
                  "name": "Srinagar",
                  "latitude": 34.0837,
                  "longitude": 74.7973,
                  "country": "India",
                  "admin1": "Jammu and Kashmir",
                  "admin2": "Srinagar",
                  "timezone": "Asia/Kolkata"
                },
                {
                  "name": "Srinagar",
                  "latitude": 30.2224,
                  "longitude": 78.7834,
                  "country": "India",
                  "admin1": "Uttarakhand",
                  "admin2": "Pauri Garhwal",
                  "timezone": "Asia/Kolkata"
                }
              ]
            }
        """.trimIndent()

        val repo = GeocodingRepository { json }
        val results = repo.searchPlaces("Srinagar")
        assertEquals(2, results.size)
        assertEquals("Jammu and Kashmir", results[0].admin1)
        assertEquals("Uttarakhand", results[1].admin1)
        assertEquals("Asia/Kolkata", results[0].timezoneId)
    }

    @Test
    fun searchPlaces_handlesEmptyAndNetworkFailure() = runTest {
        val emptyRepo = GeocodingRepository { "{}" }
        assertTrue(emptyRepo.searchPlaces("UnknownVillage").isEmpty())

        val errorRepo = GeocodingRepository { throw java.io.IOException("Offline") }
        assertTrue(errorRepo.searchPlaces("Gulmarg").isEmpty())
    }

    @Test
    fun parseGeocodingResponse_filtersInvalidCoordinatesAndNormalizesTimezone() {
        val json = """
            {
              "results": [
                {
                  "name": "BadPlace",
                  "latitude": 999.0,
                  "longitude": 74.0,
                  "timezone": "Invalid/Zone"
                },
                {
                  "name": "Baramulla",
                  "latitude": 34.209,
                  "longitude": 74.342,
                  "country": "India",
                  "admin1": "Jammu and Kashmir",
                  "timezone": "Asia/Kolkata"
                }
              ]
            }
        """.trimIndent()

        val results = GeocodingRepository.parseGeocodingResponse(json)
        assertEquals(1, results.size)
        assertEquals("Baramulla", results[0].name)
        assertEquals("Asia/Kolkata", results[0].timezoneId)
    }
}
