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
}
