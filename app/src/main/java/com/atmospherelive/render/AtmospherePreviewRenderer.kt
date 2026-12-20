package com.atmospherelive.render

import android.content.Context
import android.opengl.GLSurfaceView
import com.atmospherelive.location.LocationData
import com.atmospherelive.settings.EnvironmentOverride
import com.atmospherelive.settings.EnvironmentStateResolver
import com.atmospherelive.weather.WeatherData
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class AtmospherePreviewRenderer(context: Context) : GLSurfaceView.Renderer {

    private val renderer = HimalayanGlRenderer(context)

    fun setCustomLandscapeBitmap(bitmap: android.graphics.Bitmap?, maskBitmap: android.graphics.Bitmap? = null) {
        renderer.setCustomLandscapeBitmap(bitmap, maskBitmap)
    }
    private val startTimeMs = System.currentTimeMillis()

    @Volatile
    private var envOverride = EnvironmentOverride()

    @Volatile
    private var location = LocationData()

    @Volatile
    private var realWeather = WeatherData()

    fun updateState(
        override: EnvironmentOverride,
        loc: LocationData,
        weather: WeatherData
    ) {
        envOverride = override
        location = loc
        realWeather = weather
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        renderer.onSurfaceCreated()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        renderer.onSurfaceChanged(width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowMs = System.currentTimeMillis()
        val dayNight = EnvironmentStateResolver.resolveDayNight(
            envOverride,
            location.latitude,
            location.longitude,
            nowMs
        )
        val weatherState = EnvironmentStateResolver.resolveWeather(envOverride, realWeather)
        val elapsedSec = (nowMs - startTimeMs) / 1000f
        renderer.drawFrame(dayNight, weatherState, elapsedSec)
    }
}
