package com.atmospherelive

import android.Manifest
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.atmospherelive.databinding.ActivityMainBinding
import com.atmospherelive.location.GeocodingRepository
import com.atmospherelive.location.LocationManagerHelper
import com.atmospherelive.location.PlaceResult
import com.atmospherelive.render.AtmospherePreviewRenderer
import com.atmospherelive.render.DayNightCalculator
import com.atmospherelive.render.RenderConfig
import com.atmospherelive.service.AtmosphereWallpaperService
import com.atmospherelive.settings.EnvironmentMode
import com.atmospherelive.settings.EnvironmentStateResolver
import com.atmospherelive.settings.SettingsManager
import com.atmospherelive.weather.WeatherRepository
import com.atmospherelive.worker.BackgroundSyncManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var settingsManager: SettingsManager
    private lateinit var locationHelper: LocationManagerHelper
    private lateinit var weatherRepository: WeatherRepository
    private lateinit var previewRenderer: AtmospherePreviewRenderer
    private val uiJob = Job()
    private val uiScope = CoroutineScope(Dispatchers.Main + uiJob)

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        syncLocationAndWeather()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settingsManager = SettingsManager(this)
        locationHelper = LocationManagerHelper(this, settingsManager)
        weatherRepository = WeatherRepository(settingsManager)
        previewRenderer = AtmospherePreviewRenderer(this)

        binding.livePreviewSurface.setEGLContextClientVersion(2)
        binding.livePreviewSurface.setRenderer(previewRenderer)
        binding.previewCard.setOnClickListener {
            startActivity(Intent(this, FullscreenPreviewActivity::class.java))
        }

        binding.setWallpaperButton.setOnClickListener { openLiveWallpaperPicker() }
        binding.environmentControlButton.setOnClickListener {
            startActivity(Intent(this, EnvironmentControlActivity::class.java))
        }
        (binding.environmentControlButton.parent as? android.view.ViewGroup)?.let { parent ->
            val libraryBtn = android.widget.Button(this).apply {
                text = "Landscape Library"
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, com.atmospherelive.landscape.LandscapeLibraryActivity::class.java))
                }
            }
            parent.addView(libraryBtn)
        }
        binding.settingsButton.setOnClickListener { showSettingsDialog() }
        binding.syncWeatherButton.setOnClickListener { requestLocationAndSync() }
        binding.manualLocationButton.setOnClickListener { showManualLocationDialog() }

        BackgroundSyncManager.schedulePeriodicSync(this)
    }

    override fun onResume() {
        super.onResume()
        refreshDashboard()
        binding.livePreviewSurface.onResume()
        uiScope.launch(Dispatchers.IO) {
            val weather = settingsManager.getCachedWeather()
            val loc = settingsManager.getCachedLocation()
            val cal = java.util.Calendar.getInstance()
            val hour = cal.get(java.util.Calendar.HOUR_OF_DAY) + cal.get(java.util.Calendar.MINUTE) / 60f
            val phase = com.atmospherelive.render.DayNightCalculator.calculate(hour, loc.latitude, loc.longitude).phase
            val (_, bmp) = com.atmospherelive.landscape.LandscapeLibraryManager(this@MainActivity)
                .decodeLandscapeForWeather(weather, phase)
            previewRenderer.setCustomLandscapeBitmap(bmp)
        }
    }

    override fun onPause() {
        binding.livePreviewSurface.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        uiJob.cancel()
        super.onDestroy()
    }

    private fun requestLocationAndSync() {
        if (!locationHelper.hasLocationPermission()) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else {
            syncLocationAndWeather()
        }
    }

    private fun syncLocationAndWeather() {
        binding.weatherStatusText.text = "Weather: Syncing..."
        uiScope.launch {
            val cachedLoc = settingsManager.getCachedLocation()
            val loc = if (cachedLoc.isManual) {
                cachedLoc
            } else {
                locationHelper.detectForegroundLocation()
            }
            val weather = weatherRepository.refreshWeather(loc.latitude, loc.longitude)
            refreshDashboard(weather)
        }
    }

    private fun refreshDashboard(weatherOverride: com.atmospherelive.weather.WeatherData? = null) {
        val loc = settingsManager.getCachedLocation()
        val envOverride = settingsManager.getEnvironmentOverride()
        val dayNight = EnvironmentStateResolver.resolveDayNight(
            envOverride,
            loc.latitude,
            loc.longitude,
            System.currentTimeMillis()
        )
        val modeTag = if (envOverride.mode == EnvironmentMode.AUTOMATIC) "" else " (${envOverride.mode.name})"
        binding.phaseBadge.text = "Current Phase: ${dayNight.phase.name.replace('_', ' ')}$modeTag"

        val wallpaperManager = WallpaperManager.getInstance(this)
        val info = wallpaperManager.wallpaperInfo
        val isActive = info?.packageName == packageName &&
            info.serviceName == AtmosphereWallpaperService::class.java.name
        binding.wallpaperStatusText.text = if (isActive) {
            "Active on Home / Lock Screen"
        } else {
            "Not currently set as active wallpaper"
        }

        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isBatterySaver = powerManager?.isPowerSaveMode == true
        val targetFps = RenderConfig.resolveTargetFps(isBatterySaver)
        binding.performanceStatusText.text = if (isBatterySaver) {
            "OpenGL ES 2.0 • Battery Saver (${targetFps} FPS)"
        } else {
            "OpenGL ES 2.0 • Adaptive (${targetFps} FPS)"
        }

        val weather = weatherOverride ?: weatherRepository.getCachedWeather()
        previewRenderer.updateState(envOverride, loc, weather)
        val cacheTag = if (weather.isFromCache) " (cached)" else ""
        binding.weatherStatusText.text = String.format(
            Locale.US,
            "%s • %.1f°C • Wind %.0f km/h%s",
            weather.condition.name.replace('_', ' '),
            weather.temperatureC,
            weather.windSpeedKmh,
            cacheTag
        )

        val mode = if (loc.isManual) "Manual" else "GPS/Default"
        binding.locationStatusText.text = if (loc.placeName.isNotBlank()) {
            val regionPart = if (loc.region.isNotBlank()) ", ${loc.region}" else ""
            "$mode: ${loc.placeName}$regionPart"
        } else {
            String.format(
                Locale.US,
                "%s: %.4f, %.4f (%s)",
                mode,
                loc.latitude,
                loc.longitude,
                loc.timezoneId
            )
        }
    }

    private fun showManualLocationDialog() {
        val geocodingRepo = GeocodingRepository()
        val savedManual = settingsManager.getSavedManualLocation()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val savedPlaceLabel = TextView(this).apply {
            textSize = 13f
            setPadding(0, 0, 0, 12)
            if (savedManual != null) {
                val summary = if (savedManual.placeName.isNotBlank()) {
                    val reg = if (savedManual.region.isNotBlank()) ", ${savedManual.region}" else ""
                    "${savedManual.placeName}$reg"
                } else {
                    String.format(Locale.US, "%.4f, %.4f (%s)", savedManual.latitude, savedManual.longitude, savedManual.timezoneId)
                }
                text = "Previously saved: $summary"
            } else {
                visibility = android.view.View.GONE
            }
        }
        val searchInput = EditText(this).apply {
            hint = "Search city, town or village..."
        }
        val statusLabel = TextView(this).apply {
            text = "Type at least 2 characters to search"
            textSize = 12f
            setPadding(0, 8, 0, 8)
        }
        val resultsList = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_SINGLE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                420
            )
        }
        container.addView(savedPlaceLabel)
        container.addView(searchInput)
        container.addView(statusLabel)
        container.addView(resultsList)

        var currentResults = emptyList<PlaceResult>()
        var selectedPlace: PlaceResult? = savedManual?.let {
            PlaceResult(
                name = it.placeName.ifBlank { "Saved Location" },
                admin1 = "",
                admin2 = it.region,
                country = "",
                latitude = it.latitude,
                longitude = it.longitude,
                timezoneId = it.timezoneId
            )
        }
        var searchJob: Job? = null

        val adapter = ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice, mutableListOf())
        resultsList.adapter = adapter
        resultsList.setOnItemClickListener { _, _, position, _ ->
            selectedPlace = currentResults.getOrNull(position)
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty().trim()
                searchJob?.cancel()
                if (query.length < 2) {
                    currentResults = emptyList()
                    selectedPlace = null
                    adapter.clear()
                    statusLabel.text = "Type at least 2 characters to search"
                    return
                }
                searchJob = uiScope.launch {
                    delay(350)
                    statusLabel.text = "Searching..."
                    val places = geocodingRepo.searchPlaces(query)
                    currentResults = places
                    selectedPlace = null
                    adapter.clear()
                    adapter.addAll(places.map { it.displayTitle() })
                    statusLabel.text = if (places.isEmpty()) "No matching places found" else "Select a place:"
                }
            }
        })

        MaterialAlertDialogBuilder(this)
            .setTitle("Manual Location Search")
            .setView(container)
            .setPositiveButton("Save & Sync") { _, _ ->
                val place = selectedPlace
                if (place == null || locationHelper.setManualPlace(place) == null) {
                    Toast.makeText(this, "Please select a valid place", Toast.LENGTH_SHORT).show()
                } else {
                    syncLocationAndWeather()
                }
            }
            .setNeutralButton("Advanced (Lat/Lon)") { _, _ ->
                showAdvancedLatLonDialog()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAdvancedLatLonDialog() {
        val cached = settingsManager.getCachedLocation()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val latInput = EditText(this).apply {
            hint = "Latitude (-90 to 90)"
            setText(cached.latitude.toString())
        }
        val lonInput = EditText(this).apply {
            hint = "Longitude (-180 to 180)"
            setText(cached.longitude.toString())
        }
        val tzInput = EditText(this).apply {
            hint = "Timezone (e.g. Asia/Kolkata)"
            setText(cached.timezoneId)
        }
        container.addView(latInput)
        container.addView(lonInput)
        container.addView(tzInput)

        MaterialAlertDialogBuilder(this)
            .setTitle("Manual Location")
            .setView(container)
            .setPositiveButton("Save & Sync") { _, _ ->
                val lat = latInput.text.toString().toDoubleOrNull()
                val lon = lonInput.text.toString().toDoubleOrNull()
                val tz = tzInput.text.toString()
                if (lat == null || lon == null || locationHelper.setManualLocation(lat, lon, tz) == null) {
                    Toast.makeText(this, "Invalid coordinates", Toast.LENGTH_SHORT).show()
                } else {
                    syncLocationAndWeather()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openLiveWallpaperPicker() {
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this@MainActivity, AtmosphereWallpaperService::class.java)
            )
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }
    }

    private fun showSettingsDialog() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isBatterySaver = powerManager?.isPowerSaveMode == true
        val targetFps = RenderConfig.resolveTargetFps(isBatterySaver)

        MaterialAlertDialogBuilder(this)
            .setTitle("Atmosphere Live Settings")
            .setMessage(
                "Renderer: OpenGL ES 2.0 (EGL14)\n" +
                    "Target Frame Rate: $targetFps FPS\n" +
                    "Battery Saver Mode: ${if (isBatterySaver) "Active" else "Off"}\n" +
                    "Weather Sync: WorkManager (30m non-exact)"
            )
            .setPositiveButton("Automatic Location (GPS)") { _, _ ->
                locationHelper.useAutomaticLocation()
                requestLocationAndSync()
            }
            .setNeutralButton("Manual Location") { _, _ ->
                showManualLocationDialog()
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
