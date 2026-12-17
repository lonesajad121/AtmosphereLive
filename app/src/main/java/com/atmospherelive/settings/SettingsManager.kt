package com.atmospherelive.settings

import android.content.Context
import com.atmospherelive.location.CoordinateValidator
import com.atmospherelive.location.LocationData
import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData

class SettingsManager(context: Context) {

    private val prefs = context.getSharedPreferences("atmosphere_live_prefs", Context.MODE_PRIVATE)

    fun saveLocation(location: LocationData) {
        if (!CoordinateValidator.isValidCoordinates(location.latitude, location.longitude)) return
        val normalizedTz = CoordinateValidator.normalizeTimezone(location.timezoneId)
        val editor = prefs.edit()
            .putFloat("loc_lat", location.latitude.toFloat())
            .putFloat("loc_lon", location.longitude.toFloat())
            .putString("loc_tz", normalizedTz)
            .putBoolean("loc_manual", location.isManual)
            .putLong("loc_updated_at", location.updatedAtMillis)
            .putString("loc_place_name", location.placeName)
            .putString("loc_region", location.region)

        if (location.isManual) {
            editor
                .putBoolean("has_saved_manual", true)
                .putFloat("manual_lat", location.latitude.toFloat())
                .putFloat("manual_lon", location.longitude.toFloat())
                .putString("manual_tz", normalizedTz)
                .putString("manual_place_name", location.placeName)
                .putString("manual_region", location.region)
        }
        editor.apply()
    }

    fun getSavedManualLocation(): LocationData? {
        if (!prefs.getBoolean("has_saved_manual", false)) return null
        val lat = prefs.getFloat("manual_lat", 0f).toDouble()
        val lon = prefs.getFloat("manual_lon", 0f).toDouble()
        if (!CoordinateValidator.isValidCoordinates(lat, lon)) return null
        val tz = prefs.getString("manual_tz", LocationData.DEFAULT_TIMEZONE) ?: LocationData.DEFAULT_TIMEZONE
        val placeName = prefs.getString("manual_place_name", "") ?: ""
        val region = prefs.getString("manual_region", "") ?: ""
        return LocationData(
            latitude = lat,
            longitude = lon,
            timezoneId = CoordinateValidator.normalizeTimezone(tz),
            isManual = true,
            updatedAtMillis = System.currentTimeMillis(),
            placeName = placeName,
            region = region
        )
    }

    fun getCachedLocation(): LocationData {
        val lat = prefs.getFloat("loc_lat", LocationData.DEFAULT_LATITUDE.toFloat()).toDouble()
        val lon = prefs.getFloat("loc_lon", LocationData.DEFAULT_LONGITUDE.toFloat()).toDouble()
        val tz = prefs.getString("loc_tz", LocationData.DEFAULT_TIMEZONE) ?: LocationData.DEFAULT_TIMEZONE
        val isManual = prefs.getBoolean("loc_manual", false)
        val updatedAt = prefs.getLong("loc_updated_at", 0L)
        val placeName = prefs.getString("loc_place_name", "") ?: ""
        val region = prefs.getString("loc_region", "") ?: ""
        return if (CoordinateValidator.isValidCoordinates(lat, lon)) {
            LocationData(lat, lon, CoordinateValidator.normalizeTimezone(tz), isManual, updatedAt, placeName, region)
        } else {
            LocationData()
        }
    }

    fun saveWeather(weather: WeatherData) {
        prefs.edit()
            .putString("weather_condition", weather.condition.name)
            .putFloat("weather_temp_c", weather.temperatureC.toFloat())
            .putInt("weather_humidity", weather.relativeHumidity)
            .putFloat("weather_wind_kmh", weather.windSpeedKmh.toFloat())
            .putInt("weather_clouds", weather.cloudCoverPercent)
            .putFloat("weather_precip_mm", weather.precipitationMm.toFloat())
            .putLong("weather_updated_at", weather.updatedAtMillis)
            .apply()
    }

    fun getCachedWeather(): WeatherData {
        val condName = prefs.getString("weather_condition", WeatherCondition.CLEAR.name)
            ?: WeatherCondition.CLEAR.name
        val condition = runCatching { WeatherCondition.valueOf(condName) }
            .getOrDefault(WeatherCondition.CLEAR)
        return WeatherData(
            condition = condition,
            temperatureC = prefs.getFloat("weather_temp_c", 12f).toDouble(),
            relativeHumidity = prefs.getInt("weather_humidity", 50),
            windSpeedKmh = prefs.getFloat("weather_wind_kmh", 5f).toDouble(),
            cloudCoverPercent = prefs.getInt("weather_clouds", 0),
            precipitationMm = prefs.getFloat("weather_precip_mm", 0f).toDouble(),
            updatedAtMillis = prefs.getLong("weather_updated_at", 0L),
            isFromCache = true
        )
    }

    fun saveEnvironmentOverride(override: EnvironmentOverride) {
        prefs.edit()
            .putString("env_mode", override.mode.name)
            .putString("env_time_of_day", override.timeOfDay.name)
            .putString("env_weather_type", override.weatherType.name)
            .apply()
    }

    fun getEnvironmentOverride(): EnvironmentOverride {
        val modeName = prefs.getString("env_mode", EnvironmentMode.AUTOMATIC.name) ?: EnvironmentMode.AUTOMATIC.name
        val timeName = prefs.getString("env_time_of_day", ManualTimeOfDay.DAY.name) ?: ManualTimeOfDay.DAY.name
        val weatherName = prefs.getString("env_weather_type", ManualWeatherType.CLEAR.name) ?: ManualWeatherType.CLEAR.name
        return EnvironmentOverride(
            mode = runCatching { EnvironmentMode.valueOf(modeName) }.getOrDefault(EnvironmentMode.AUTOMATIC),
            timeOfDay = runCatching { ManualTimeOfDay.valueOf(timeName) }.getOrDefault(ManualTimeOfDay.DAY),
            weatherType = runCatching { ManualWeatherType.valueOf(weatherName) }.getOrDefault(ManualWeatherType.CLEAR)
        )
    }
}
