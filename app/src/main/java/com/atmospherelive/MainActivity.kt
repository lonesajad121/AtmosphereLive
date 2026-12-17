package com.atmospherelive

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import androidx.appcompat.app.AppCompatActivity
import com.atmospherelive.databinding.ActivityMainBinding
import com.atmospherelive.render.DayNightCalculator
import com.atmospherelive.render.RenderConfig
import com.atmospherelive.service.AtmosphereWallpaperService
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.setWallpaperButton.setOnClickListener {
            openLiveWallpaperPicker()
        }

        binding.settingsButton.setOnClickListener {
            showSettingsDialog()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDashboard()
    }

    private fun refreshDashboard() {
        val cal = Calendar.getInstance()
        val hourFloat = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f
        val phase = DayNightCalculator.classifyPhase(hourFloat)
        binding.phaseBadge.text = "Current Phase: ${phase.name.replace('_', ' ')}"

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
                    "Battery Saver Mode: ${if (isBatterySaver) "Active" else "Off"}\n\n" +
                    "Weather, GPS, and full customization panels will be added in upcoming phases."
            )
            .setPositiveButton("OK", null)
            .show()
    }
}
