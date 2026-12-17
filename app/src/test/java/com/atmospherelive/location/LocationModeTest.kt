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
}
