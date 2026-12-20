package com.atmospherelive.service

import android.content.Context
import kotlinx.coroutines.launch
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.atmospherelive.location.LocationData
import com.atmospherelive.render.DayNightCalculator
import com.atmospherelive.render.HimalayanGlRenderer
import com.atmospherelive.render.RenderConfig
import com.atmospherelive.render.WeatherRenderMapper
import com.atmospherelive.render.WeatherRenderState
import com.atmospherelive.settings.EnvironmentOverride
import com.atmospherelive.settings.EnvironmentStateResolver
import com.atmospherelive.settings.SettingsManager
import java.util.Calendar
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class AtmosphereWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = AtmosphereEngine()

    inner class AtmosphereEngine : Engine() {

        private var renderThread: GlRenderThread? = null
        private val threadLifecycleLock = Any()
        private val weatherExecutor: ExecutorService = Executors.newSingleThreadExecutor()
        private lateinit var settingsManager: SettingsManager

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            settingsManager = SettingsManager(applicationContext)
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            synchronized(threadLifecycleLock) {
                if (!stopRenderThread()) {
                    android.util.Log.e("AtmosphereWallpaper", "Cannot start new GlRenderThread while previous thread is alive")
                    return
                }
                renderThread = GlRenderThread(applicationContext, holder).also {
                    it.start()
                }
            }
            refreshWeatherSnapshotAsync()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            renderThread?.onSurfaceChanged(width, height)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) {
                refreshWeatherSnapshotAsync()
                renderThread?.let { thread ->
                    landscapeJob?.cancel()
                    landscapeJob = landscapeScope.launch {
                        val settings = com.atmospherelive.settings.SettingsManager(this@AtmosphereWallpaperService)
                        val weather = settings.getCachedWeather()
                        val loc = settings.getActiveLocation()
                        val cal = java.util.Calendar.getInstance()
                        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY) + cal.get(java.util.Calendar.MINUTE) / 60f
                        val phase = com.atmospherelive.render.DayNightCalculator.calculate(hour, loc.latitude, loc.longitude).phase
                        val (resolvedId, bmp) = com.atmospherelive.landscape.LandscapeLibraryManager(this@AtmosphereWallpaperService)
                            .decodeLandscapeForWeather(weather, phase)
                        if (resolvedId != null && resolvedId == lastLandscapeId) {
                            bmp?.recycle()
                        } else {
                            lastLandscapeId = resolvedId
                            thread.setCustomLandscapeBitmap(bmp)
                        }
                    }
                }
            }
            renderThread?.setVisible(visible)
        }

        private val landscapeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        private var landscapeJob: kotlinx.coroutines.Job? = null
        private var lastLandscapeId: String? = null

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            landscapeJob?.cancel()
            super.onSurfaceDestroyed(holder)
            stopRenderThread()
        }

        override fun onDestroy() {
            stopRenderThread()
            weatherExecutor.shutdownNow()
            super.onDestroy()
        }

        private fun refreshWeatherSnapshotAsync() {
            if (weatherExecutor.isShutdown) return
            weatherExecutor.execute {
                val cached = settingsManager.getCachedWeather()
                val cachedLoc = settingsManager.getCachedLocation()
                val envOverride = settingsManager.getEnvironmentOverride()
                val snapshot = EnvironmentStateResolver.resolveWeather(envOverride, cached)
                android.util.Log.d(
                    "AtmosphereWallpaper",
                    "EnvMode=${envOverride.mode}, Raw WeatherData: cond=${cached.condition}, clouds=${cached.cloudCoverPercent}% | " +
                        "RenderState: effect=${snapshot.effectType}, cloudCov=${snapshot.cloudCoverage}"
                )
                renderThread?.updateWeatherState(snapshot, cachedLoc, envOverride)
            }
        }

        private fun stopRenderThread(): Boolean = synchronized(threadLifecycleLock) {
            val thread = renderThread ?: return@synchronized true
            thread.requestExitAndWait()
            if (thread.isAlive) {
                thread.interrupt()
                try {
                    thread.join(500)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                if (thread.isAlive) {
                    android.util.Log.e("AtmosphereWallpaper", "Previous GlRenderThread still alive after interrupt; retaining reference")
                    return@synchronized false
                }
            }
            renderThread = null
            true
        }
    }

    private class GlRenderThread(
        private val context: Context,
        private val holder: SurfaceHolder
    ) : Thread("AtmosphereGlThread") {

        private val lock = Object()
        private var shouldExit = false
        private var visible = false
        private var width = 0
        private var height = 0
        private var sizeChanged = false

        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        private val renderer = HimalayanGlRenderer(context)

        fun setCustomLandscapeBitmap(bitmap: android.graphics.Bitmap?) {
            renderer.setCustomLandscapeBitmap(bitmap)
        }
        private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        private val startTimeMs = System.currentTimeMillis()
        @Volatile
        private var latestWeatherState = WeatherRenderState()
        @Volatile
        private var latestLocation = LocationData()
        @Volatile
        private var latestEnvironmentOverride = EnvironmentOverride()

        fun updateWeatherState(
            state: WeatherRenderState,
            location: LocationData,
            envOverride: EnvironmentOverride
        ) {
            latestWeatherState = state
            latestLocation = location
            latestEnvironmentOverride = envOverride
        }

        fun setVisible(isVisible: Boolean) {
            if (isVisible) {
                renderer.resetFrameTiming()
            }
            synchronized(lock) {
                visible = isVisible
                lock.notifyAll()
            }
        }

        fun onSurfaceChanged(w: Int, h: Int) {
            synchronized(lock) {
                width = w
                height = h
                sizeChanged = true
                lock.notifyAll()
            }
        }

        fun requestExitAndWait() {
            synchronized(lock) {
                shouldExit = true
                lock.notifyAll()
            }
            try {
                join(1500)
            } catch (_: InterruptedException) {
                currentThread().interrupt()
            }
        }

        override fun run() {
            if (!initEgl()) {
                releaseEgl()
                return
            }

            renderer.onSurfaceCreated()

            while (true) {
                var currentWidth = 0
                var currentHeight = 0
                var changed = false
                var exitLoop = false

                synchronized(lock) {
                    while (!shouldExit && (!visible || width <= 0 || height <= 0)) {
                        try {
                            lock.wait()
                        } catch (_: InterruptedException) {
                            shouldExit = true
                            break
                        }
                    }
                    if (shouldExit) {
                        exitLoop = true
                    } else {
                        currentWidth = width
                        currentHeight = height
                        changed = sizeChanged
                        sizeChanged = false
                    }
                }

                if (exitLoop) break

                if (changed) {
                    renderer.onSurfaceChanged(currentWidth, currentHeight)
                }

                val nowMs = System.currentTimeMillis()
                val loc = latestLocation
                val state = EnvironmentStateResolver.resolveDayNight(
                    latestEnvironmentOverride,
                    loc.latitude,
                    loc.longitude,
                    nowMs
                )
                val elapsedSec = (nowMs - startTimeMs) / 1000f

                renderer.drawFrame(state, latestWeatherState, elapsedSec)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)

                val isBatterySaver = powerManager?.isPowerSaveMode == true
                val targetFps = RenderConfig.resolveTargetFps(isBatterySaver)
                val sleepMs = RenderConfig.frameIntervalMs(targetFps)
                try {
                    sleep(sleepMs)
                } catch (_: InterruptedException) {
                    break
                }
            }

            releaseEgl()
        }

        private fun initEgl(): Boolean {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )

            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)) {
                return false
            }
            val config = configs[0] ?: return false

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return false

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, holder.surface, surfaceAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return false

            return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        }

        private fun releaseEgl() {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    eglSurface = EGL14.EGL_NO_SURFACE
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                    eglContext = EGL14.EGL_NO_CONTEXT
                }
                EGL14.eglTerminate(eglDisplay)
                eglDisplay = EGL14.EGL_NO_DISPLAY
            }
        }
    }
}
