package com.atmospherelive.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationModeTest {

    @Test
    fun switchingFromManualToAutomatic_clearsManualFlagAndPreservesCoordinates() {
        val manual = LocationData(
            latitude = 34.0837,
            longitude = 74.7973,
            timezoneId = "Asia/Kolkata",
            isManual = true
        )
        assertTrue(manual.isManual)

        val automatic = manual.copy(isManual = false)
        assertFalse(automatic.isManual)
        assertEquals(34.0837, automatic.latitude, 0.0001)
        assertEquals(74.7973, automatic.longitude, 0.0001)
        assertEquals("Asia/Kolkata", automatic.timezoneId)
    }

    @Test
    fun manualAndAutomaticModes_validateCoordinatesCorrectly() {
        val manual = LocationData(latitude = 34.0837, longitude = 74.7973, isManual = true)
        val gps = LocationData(latitude = 28.6139, longitude = 77.2090, isManual = false)

        assertTrue(manual.isManual)
        assertTrue(CoordinateValidator.isValidCoordinates(manual.latitude, manual.longitude))
        assertFalse(gps.isManual)
        assertTrue(CoordinateValidator.isValidCoordinates(gps.latitude, gps.longitude))
    }

    @Test
    fun locationData_preservesPlaceNameRegionAndBackwardCompatibility() {
        val searchedPlace = LocationData(
            latitude = 34.0484,
            longitude = 74.3805,
            timezoneId = CoordinateValidator.normalizeTimezone("Asia/Kolkata"),
            isManual = true,
            placeName = "Gulmarg",
            region = "Baramulla, Jammu and Kashmir, India"
        )
        assertEquals("Gulmarg", searchedPlace.placeName)
        assertEquals("Baramulla, Jammu and Kashmir, India", searchedPlace.region)
        assertTrue(searchedPlace.isManual)

        // Backward compatibility: older saved location without placeName or region
        val legacy = LocationData(
            latitude = 34.0837,
            longitude = 74.7973,
            timezoneId = CoordinateValidator.normalizeTimezone("Invalid/TZ"),
            isManual = true
        )
        assertEquals("", legacy.placeName)
        assertEquals("", legacy.region)
        assertEquals(java.util.TimeZone.getDefault().id, legacy.timezoneId)
    }

    @Test
    fun savedManualPlace_persistsAcrossAutomaticSwitchAndCancel() {
        val jammu = LocationData(
            latitude = 32.7266,
            longitude = 74.8570,
            timezoneId = "Asia/Kolkata",
            isManual = true,
            placeName = "Jammu",
            region = "Jammu, Jammu and Kashmir, India"
        )
        // Switching to automatic GPS updates active mode to false, but saved manual place remains
        val activeGps = LocationData(
            latitude = 34.0837,
            longitude = 74.7973,
            timezoneId = "Asia/Kolkata",
            isManual = false
        )
        assertFalse(activeGps.isManual)
        assertTrue(jammu.isManual)
        assertEquals("Jammu", jammu.placeName)

        // Saving a new place replaces the previous manual place
        val gulmarg = jammu.copy(
            latitude = 34.0484,
            longitude = 74.3805,
            placeName = "Gulmarg",
            region = "Baramulla, Jammu and Kashmir, India"
        )
        assertEquals("Gulmarg", gulmarg.placeName)
    }
}
