package com.atmospherelive

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.atmospherelive.databinding.ActivityFullscreenPreviewBinding
import com.atmospherelive.render.AtmospherePreviewRenderer
import com.atmospherelive.settings.SettingsManager

class FullscreenPreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFullscreenPreviewBinding
    private lateinit var previewRenderer: AtmospherePreviewRenderer
    private lateinit var settingsManager: SettingsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFullscreenPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settingsManager = SettingsManager(this)
        previewRenderer = AtmospherePreviewRenderer(this)

        binding.fullscreenPreviewSurface.setEGLContextClientVersion(2)
        binding.fullscreenPreviewSurface.setRenderer(previewRenderer)

        binding.closePreviewButton.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        previewRenderer.updateState(
            settingsManager.getEnvironmentOverride(),
            settingsManager.getCachedLocation(),
            settingsManager.getCachedWeather()
        )
        binding.fullscreenPreviewSurface.onResume()
    }

    override fun onPause() {
        binding.fullscreenPreviewSurface.onPause()
        super.onPause()
    }
}
