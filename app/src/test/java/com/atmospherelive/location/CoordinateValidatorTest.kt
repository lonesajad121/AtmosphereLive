package com.atmospherelive.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class CoordinateValidatorTest {

    @Test
    fun isValidCoordinates_acceptsValidRanges() {
        assertTrue(CoordinateValidator.isValidCoordinates(34.0837, 74.7973))
        assertTrue(CoordinateValidator.isValidCoordinates(-90.0, -180.0))
        assertTrue(CoordinateValidator.isValidCoordinates(90.0, 180.0))
    }

    @Test
    fun isValidCoordinates_rejectsOutOfRangeAndNaN() {
        assertFalse(CoordinateValidator.isValidCoordinates(91.0, 0.0))
        assertFalse(CoordinateValidator.isValidCoordinates(0.0, 181.0))
        assertFalse(CoordinateValidator.isValidCoordinates(Double.NaN, 74.0))
        assertFalse(CoordinateValidator.isValidCoordinates(34.0, Double.POSITIVE_INFINITY))
    }

    @Test
    fun normalizeTimezone_fallsBackForInvalidIds() {
        assertEquals("Asia/Kolkata", CoordinateValidator.normalizeTimezone("Asia/Kolkata"))
        assertEquals(TimeZone.getDefault().id, CoordinateValidator.normalizeTimezone("Invalid/Zone"))
        assertEquals(TimeZone.getDefault().id, CoordinateValidator.normalizeTimezone("  "))
    }
}
