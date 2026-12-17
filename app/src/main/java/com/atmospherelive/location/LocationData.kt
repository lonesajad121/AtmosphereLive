package com.atmospherelive.location

data class LocationData(
    val latitude: Double = DEFAULT_LATITUDE,
    val longitude: Double = DEFAULT_LONGITUDE,
    val timezoneId: String = DEFAULT_TIMEZONE,
    val isManual: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val placeName: String = "",
    val region: String = ""
) {
    companion object {
        const val DEFAULT_LATITUDE = 34.0837   // Srinagar, Kashmir
        const val DEFAULT_LONGITUDE = 74.7973
        const val DEFAULT_TIMEZONE = "Asia/Kolkata"
    }
}
