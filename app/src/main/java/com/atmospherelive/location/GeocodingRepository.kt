package com.atmospherelive.location

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class PlaceResult(
    val name: String,
    val admin1: String,
    val admin2: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    val timezoneId: String
) {
    fun displayTitle(): String {
        val regionParts = listOf(admin2, admin1, country).filter { it.isNotBlank() }
        return if (regionParts.isEmpty()) name else "$name — ${regionParts.joinToString(", ")}"
    }

    fun regionSummary(): String =
        listOf(admin2, admin1, country).filter { it.isNotBlank() }.joinToString(", ")
}

class GeocodingRepository(
    private val fetcher: suspend (String) -> String? = ::defaultGeocodingFetch
) {

    suspend fun searchPlaces(query: String): List<PlaceResult> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val rawJson = try {
            fetcher(trimmed)
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        return parseGeocodingResponse(rawJson)
    }

    companion object {
        fun parseGeocodingResponse(jsonString: String): List<PlaceResult> {
            if (jsonString.isBlank()) return emptyList()
            return try {
                val root = JSONObject(jsonString)
                val results = root.optJSONArray("results") ?: return emptyList()
                val list = mutableListOf<PlaceResult>()
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val name = item.optString("name", "").trim()
                    val lat = item.optDouble("latitude", Double.NaN)
                    val lon = item.optDouble("longitude", Double.NaN)
                    if (name.isEmpty() || !CoordinateValidator.isValidCoordinates(lat, lon)) continue

                    val admin1 = item.optString("admin1", "").trim()
                    val admin2 = item.optString("admin2", "").trim()
                    val country = item.optString("country", "").trim()
                    val tz = CoordinateValidator.normalizeTimezone(item.optString("timezone", ""))

                    list.add(
                        PlaceResult(
                            name = name,
                            admin1 = admin1,
                            admin2 = admin2,
                            country = country,
                            latitude = lat,
                            longitude = lon,
                            timezoneId = tz
                        )
                    )
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }

        suspend fun defaultGeocodingFetch(query: String): String? = withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val urlString =
                "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=10&language=en&format=json"
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
            }
            try {
                if (connection.responseCode in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    null
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}
