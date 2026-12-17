package com.atmospherelive.location

import java.util.TimeZone

object CoordinateValidator {

    fun isValidLatitude(lat: Double): Boolean =
        lat.isFinite() && lat >= -90.0 && lat <= 90.0

    fun isValidLongitude(lon: Double): Boolean =
        lon.isFinite() && lon >= -180.0 && lon <= 180.0

    fun isValidCoordinates(lat: Double, lon: Double): Boolean =
        isValidLatitude(lat) && isValidLongitude(lon)

    fun normalizeTimezone(timezoneId: String?): String {
        if (timezoneId.isNullOrBlank()) return TimeZone.getDefault().id
        val trimmed = timezoneId.trim()
        return if (TimeZone.getAvailableIDs().contains(trimmed)) trimmed else TimeZone.getDefault().id
    }
}
