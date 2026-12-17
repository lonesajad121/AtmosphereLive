package com.atmospherelive.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.atmospherelive.settings.SettingsManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.TimeZone
import kotlin.coroutines.resume

class LocationManagerHelper(
    private val context: Context,
    private val settingsManager: SettingsManager
) {

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun detectForegroundLocation(): LocationData {
        val cached = settingsManager.getCachedLocation()
        if (cached.isManual || !hasLocationPermission()) {
            return cached
        }

        val fusedLocation = tryFusedLocation()
        val resolved = fusedLocation ?: tryPlatformLocationManager()

        return if (resolved != null) {
            settingsManager.saveLocation(resolved)
            resolved
        } else {
            cached
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun tryFusedLocation(): LocationData? {
        return try {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            suspendCancellableCoroutine { cont ->
                fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener { loc ->
                        if (loc != null && CoordinateValidator.isValidCoordinates(loc.latitude, loc.longitude)) {
                            cont.resume(
                                LocationData(
                                    latitude = loc.latitude,
                                    longitude = loc.longitude,
                                    timezoneId = TimeZone.getDefault().id,
                                    isManual = false,
                                    updatedAtMillis = System.currentTimeMillis()
                                )
                            )
                        } else {
                            cont.resume(null)
                        }
                    }
                    .addOnFailureListener {
                        cont.resume(null)
                    }
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryPlatformLocationManager(): LocationData? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: return null
            if (!CoordinateValidator.isValidCoordinates(loc.latitude, loc.longitude)) return null
            LocationData(
                latitude = loc.latitude,
                longitude = loc.longitude,
                timezoneId = TimeZone.getDefault().id,
                isManual = false,
                updatedAtMillis = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }

    fun setManualLocation(lat: Double, lon: Double, timezoneId: String?): LocationData? {
        if (!CoordinateValidator.isValidCoordinates(lat, lon)) return null
        val normalizedTz = CoordinateValidator.normalizeTimezone(timezoneId)
        val manual = LocationData(
            latitude = lat,
            longitude = lon,
            timezoneId = normalizedTz,
            isManual = true,
            updatedAtMillis = System.currentTimeMillis()
        )
        settingsManager.saveLocation(manual)
        return manual
    }

    fun setManualPlace(place: PlaceResult): LocationData? {
        if (!CoordinateValidator.isValidCoordinates(place.latitude, place.longitude)) return null
        val normalizedTz = CoordinateValidator.normalizeTimezone(place.timezoneId)
        val manual = LocationData(
            latitude = place.latitude,
            longitude = place.longitude,
            timezoneId = normalizedTz,
            isManual = true,
            updatedAtMillis = System.currentTimeMillis(),
            placeName = place.name,
            region = place.regionSummary()
        )
        settingsManager.saveLocation(manual)
        return manual
    }

    fun useAutomaticLocation(): LocationData {
        val cached = settingsManager.getCachedLocation()
        val updated = cached.copy(
            isManual = false,
            updatedAtMillis = System.currentTimeMillis()
        )
        settingsManager.saveLocation(updated)
        return updated
    }
}
