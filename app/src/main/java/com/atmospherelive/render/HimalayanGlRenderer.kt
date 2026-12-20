package com.atmospherelive.render

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import com.atmospherelive.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class HimalayanGlRenderer(private val context: Context) {

    private var skyProgram = 0
    private var solidProgram = 0
    private var rainProgram = 0
    private var fogProgram = 0
    private var mountainProgram = 0
    private var snowProgram = 0
    private var bgTexProgram = 0
    private var discProgram = 0
    private var moonProgram = 0
    private var moonDrawLogged = false
    private var lastMoonVisibleDiag: Boolean? = null
    private var cloudProgram = 0
    private var blitProgram = 0
    private var dropletProgram = 0
    private var trailProgram = 0
    private var cloudBaseTexId = 0
    private var cloudWispyTexId = 0
    private var cloudLutTexId = 0
    private var moonTexId = 0
    private var customLandscapeTexId = 0
    private var customLandscapeMaskTexId = 0
    private var customLandscapeAspect = 1f
    private val pendingCustomLandscape = java.util.concurrent.atomic.AtomicReference<android.graphics.Bitmap?>(null)
    private val pendingCustomLandscapeMask = java.util.concurrent.atomic.AtomicReference<android.graphics.Bitmap?>(null)
    private var clearCustomLandscapePending = java.util.concurrent.atomic.AtomicBoolean(false)
    private val snowBgTexIds = IntArray(4)
    private val snowBgAspects = FloatArray(4) { 1f }
    private var fboId = 0
    private var fboTexId = 0
    private var fboWidth = 0
    private var fboHeight = 0
    private var fboReady = false
    private var fboFailed = false
    private var surfaceValid = false
    private var aspectRatio = 0.5625f
    private var viewportWidth = 0
    private var viewportHeight = 0
    private var lastElapsedSec = -1f
    private var cloudTimeSec = 0f
    private var smoothedCloudCoverage = -1f
    private var smoothedOvercast = -1f
    private var smoothedFogDensity = -1f
    private var smoothedWindDirSign = 1f

    private val skyBuffer: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, 1f, 1f,
            -1f, -1f, 0f,
            1f, 1f, 1f,
            1f, -1f, 0f
        )
    )

    private val mountainSegments = 64
    private val mountainVertexCount = (mountainSegments + 1) * 2
    private val farMountainBuffer = buildProceduralMountainStrip(
        baseY = -1.0f, minH = 0.06f, maxH = 0.42f, seed = 1.7f, segments = mountainSegments
    )
    private val midMountainBuffer = buildProceduralMountainStrip(
        baseY = -1.0f, minH = -0.18f, maxH = 0.18f, seed = 4.3f, segments = mountainSegments
    )
    private val nearMountainBuffer = buildProceduralMountainStrip(
        baseY = -1.0f, minH = -0.44f, maxH = -0.06f, seed = 8.9f, segments = mountainSegments
    )

    private val starCoords = FloatArray(80 * 2) { i ->
        if (i % 2 == 0) Random.nextFloat() * 1.9f - 0.95f else Random.nextFloat() * 0.85f + 0.05f
    }
    private val starBuffer = createFloatBuffer(starCoords)
    private val moonVertices = FloatArray(8)
    private val moonBuffer = createFloatBuffer(moonVertices)
    private val cloudBandVertices = FloatArray(8)
    private val cloudBandBuffer = createFloatBuffer(cloudBandVertices)
    private val discBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, 1f,
            -1f, -1f,
            1f, 1f,
            1f, -1f
        )
    )

    // Pre-allocated weather particle pools (zero per-frame allocations)
    private val maxRainDrops = 120
    private val rainX = FloatArray(maxRainDrops) { Random.nextFloat() * 2f - 1f }
    private val rainY = FloatArray(maxRainDrops) { Random.nextFloat() * 2f - 1f }
    private val rainSpeed = FloatArray(maxRainDrops) { i ->
        if (i < maxRainDrops / 2) 0.028f + Random.nextFloat() * 0.018f
        else 0.048f + Random.nextFloat() * 0.025f
    }
    private val rainLength = FloatArray(maxRainDrops) { i ->
        if (i < maxRainDrops / 2) 0.026f + Random.nextFloat() * 0.016f
        else 0.042f + Random.nextFloat() * 0.024f
    }
    private val rainWidthJitter = FloatArray(maxRainDrops) { 0.75f + Random.nextFloat() * 0.50f }
    private val rainSlantJitter = FloatArray(maxRainDrops) { 0.85f + Random.nextFloat() * 0.40f }
    private val rainVertices = FloatArray(maxRainDrops * 18)
    private val rainBuffer = createFloatBuffer(rainVertices)

    private val maxSnowFlakes = 110
    private val snowX = FloatArray(maxSnowFlakes) { Random.nextFloat() * 2f - 1f }
    private val snowBaseX = FloatArray(maxSnowFlakes)
    private var snowInitialized = false
    private val resetTimingPending = AtomicBoolean(false)
    private val snowDepth = FloatArray(maxSnowFlakes) { i ->
        when {
            i < (maxSnowFlakes * 0.55f).toInt() -> Random.nextFloat() * 0.45f
            i < (maxSnowFlakes * 0.87f).toInt() -> 0.45f + Random.nextFloat() * 0.35f
            else -> 0.80f + Random.nextFloat() * 0.20f
        }
    }
    private val snowSize = FloatArray(maxSnowFlakes) { i -> snowSizeForDepth(snowDepth[i]) }
    private val snowAlpha = FloatArray(maxSnowFlakes) { i -> snowAlphaForDepth(snowDepth[i]) }
    private val snowY = FloatArray(maxSnowFlakes) { Random.nextFloat() * 2f - 1f }
    private val snowSpeed = FloatArray(maxSnowFlakes) { i ->
        snowSpeedForDepth(0.006f + Random.nextFloat() * 0.008f, snowDepth[i])
    }
    private val snowPhase = FloatArray(maxSnowFlakes) { Random.nextFloat() * 6.28f }
    private val snowVertices = FloatArray(maxSnowFlakes * 5)
    private val snowBuffer = createFloatBuffer(snowVertices)

    private val cloudX = floatArrayOf(-0.8f, -0.2f, 0.45f, -0.55f, 0.15f, 0.75f)
    private val cloudY = floatArrayOf(0.62f, 0.72f, 0.58f, 0.46f, 0.68f, 0.50f)

    private val maxGlassDroplets = 64
    private val dropletActive = BooleanArray(maxGlassDroplets) { true }
    private val dropletX = FloatArray(maxGlassDroplets) { Random.nextFloat() * 1.9f - 0.95f }
    private val dropletY = FloatArray(maxGlassDroplets) { Random.nextFloat() * 1.9f - 0.95f }
    private val dropletRadius = FloatArray(maxGlassDroplets) { i ->
        if (i < 42) 0.008f + Random.nextFloat() * 0.008f else 0.017f + Random.nextFloat() * 0.013f
    }
    private val dropletSpeed = FloatArray(maxGlassDroplets) { i ->
        if (i < 42) 0f else 0.0018f + Random.nextFloat() * 0.0035f
    }
    private val dropletVertices = FloatArray(maxGlassDroplets * 6 * 5)
    private val dropletBuffer = createFloatBuffer(dropletVertices)
    private val trailVertices = FloatArray(22 * 6 * 4)
    private val trailBuffer = createFloatBuffer(trailVertices)

    fun onSurfaceCreated() {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        skyProgram = createProgram(SKY_VERTEX_SHADER, SKY_FRAGMENT_SHADER)
        solidProgram = createProgram(SOLID_VERTEX_SHADER, SOLID_FRAGMENT_SHADER)
        rainProgram = createProgram(RAIN_VERTEX_SHADER, RAIN_FRAGMENT_SHADER)
        fogProgram = createProgram(FOG_VERTEX_SHADER, FOG_FRAGMENT_SHADER)
        mountainProgram = createProgram(MOUNTAIN_VERTEX_SHADER, MOUNTAIN_FRAGMENT_SHADER)
        snowProgram = createProgram(SNOW_VERTEX_SHADER, SNOW_FRAGMENT_SHADER)
        bgTexProgram = createProgram(BG_TEX_VERTEX_SHADER, BG_TEX_FRAGMENT_SHADER)
        discProgram = createProgram(DISC_VERTEX_SHADER, DISC_FRAGMENT_SHADER)
        moonProgram = createProgram(DISC_VERTEX_SHADER, MOON_FRAGMENT_SHADER)
        moonDrawLogged = false
        lastMoonVisibleDiag = null
        val moonProgErr = GLES20.glGetError()
        android.util.Log.d("AtmosphereMoon", "onSurfaceCreated: moonProgram=$moonProgram glErr=$moonProgErr")
        if (moonProgram == 0) {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, DISC_VERTEX_SHADER)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, MOON_FRAGMENT_SHADER)
            val vsLog = if (vs != 0) GLES20.glGetShaderInfoLog(vs) else "compileFailed"
            val fsLog = if (fs != 0) GLES20.glGetShaderInfoLog(fs) else "compileFailed"
            var linkLog = "skipped"
            if (vs != 0 && fs != 0) {
                val diagProg = GLES20.glCreateProgram()
                if (diagProg != 0) {
                    GLES20.glAttachShader(diagProg, vs)
                    GLES20.glAttachShader(diagProg, fs)
                    GLES20.glLinkProgram(diagProg)
                    val linkStatus = IntArray(1)
                    GLES20.glGetProgramiv(diagProg, GLES20.GL_LINK_STATUS, linkStatus, 0)
                    linkLog = if (linkStatus[0] == 0) GLES20.glGetProgramInfoLog(diagProg) else "ok"
                    GLES20.glDeleteProgram(diagProg)
                }
            }
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            android.util.Log.e("AtmosphereMoon", "moonProgram failed: vs=$vs ($vsLog) fs=$fs ($fsLog) link=$linkLog")
        }
        cloudProgram = createProgram(CLOUD_VERTEX_SHADER, CLOUD_FRAGMENT_SHADER)
        blitProgram = createProgram(BLIT_VERTEX_SHADER, BLIT_FRAGMENT_SHADER)
        dropletProgram = createProgram(DROPLET_VERTEX_SHADER, DROPLET_FRAGMENT_SHADER)
        trailProgram = createProgram(TRAIL_VERTEX_SHADER, TRAIL_FRAGMENT_SHADER)

        // Context was created/recreated: reset FBO handles without deleting stale IDs
        fboId = 0
        fboTexId = 0
        fboReady = false
        fboFailed = false
        surfaceValid = false

        releaseCloudTextures()
        cloudBaseTexId = loadRepeatingTexture(R.drawable.cloud_base)
        cloudWispyTexId = loadRepeatingTexture(R.drawable.cloud_wispy)
        cloudLutTexId = loadClampedLutTexture(R.drawable.cloud_lut)
        moonTexId = loadClampedLutTexture(R.drawable.moon_surface)
        loadSnowBgTextures()
    }

    private fun releaseCloudTextures() {
        val ids = intArrayOf(cloudBaseTexId, cloudWispyTexId, cloudLutTexId).filter { it != 0 }.toIntArray()
        if (ids.isNotEmpty()) {
            GLES20.glDeleteTextures(ids.size, ids, 0)
        }
        cloudBaseTexId = 0
        cloudWispyTexId = 0
        cloudLutTexId = 0
    }

    private fun loadClampedLutTexture(resId: Int): Int {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = BitmapFactory.decodeResource(context.resources, resId, options) ?: return 0
        val maxSize = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxSize, 0)
        if (maxSize[0] in 1 until maxOf(bitmap.width, bitmap.height)) {
            bitmap.recycle()
            return 0
        }
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        if (texIds[0] == 0) {
            bitmap.recycle()
            return 0
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, bitmap, 0)
        bitmap.recycle()
        return texIds[0]
    }

    private fun loadRepeatingTexture(resId: Int): Int {
        val bitmap = BitmapFactory.decodeResource(context.resources, resId) ?: return 0
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        if (texId != 0) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        }
        bitmap.recycle()
        return texId
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        if (width <= 0 || height <= 0) {
            surfaceValid = false
            viewportWidth = 0
            viewportHeight = 0
            releaseFbo()
            return
        }
        GLES20.glViewport(0, 0, width, height)
        viewportWidth = width
        viewportHeight = height
        aspectRatio = width.toFloat() / height.toFloat()
        releaseFbo()
        fboFailed = false
        surfaceValid = true
        Log.d("HimalayanGlRenderer", "onSurfaceChanged: ${width}x${height}, aspect=$aspectRatio")
    }

    private fun releaseFbo() {
        if (fboId != 0) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            fboId = 0
        }
        if (fboTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(fboTexId), 0)
            fboTexId = 0
        }
        fboReady = false
    }

    private fun ensureFbo(): Boolean {
        if (!surfaceValid || fboFailed || viewportWidth <= 0 || viewportHeight <= 0) return false
        if (fboReady && fboId != 0 && fboTexId != 0) return true

        fboWidth = (viewportWidth * 0.75f).toInt().coerceAtLeast(1)
        fboHeight = (viewportHeight * 0.75f).toInt().coerceAtLeast(1)

        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        fboTexId = texIds[0]
        if (fboTexId == 0) {
            fboFailed = true
            return false
        }

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        for (attempt in 0 until 8) {
            val preErr = GLES20.glGetError()
            if (preErr == GLES20.GL_NO_ERROR) break
            Log.w("HimalayanGlRenderer", "Drained pre-existing glError before FBO alloc: $preErr")
        }
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            fboWidth, fboHeight, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        )
        val texErr = GLES20.glGetError()
        if (texErr != GLES20.GL_NO_ERROR) {
            Log.e("HimalayanGlRenderer", "FBO glTexImage2D failed: glError=$texErr; falling back to direct render")
            releaseFbo()
            fboFailed = true
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            return false
        }

        val fboIds = IntArray(1)
        GLES20.glGenFramebuffers(1, fboIds, 0)
        fboId = fboIds[0]
        if (fboId == 0) {
            releaseFbo()
            fboFailed = true
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            return false
        }

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D, fboTexId, 0
        )
        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            Log.e("HimalayanGlRenderer", "FBO incomplete: status=$status; falling back to direct render")
            releaseFbo()
            fboFailed = true
            return false
        }
        fboReady = true
        return true
    }

    private var transitionFromWeather: WeatherRenderState? = null
    private var transitionToWeather: WeatherRenderState? = null
    private var transitionProgress = 1f

    private fun resolveSmoothWeather(target: WeatherRenderState, dt: Float): WeatherRenderState {
        val currentTo = transitionToWeather
        if (transitionFromWeather == null || currentTo == null) {
            transitionFromWeather = target
            transitionToWeather = target
            transitionProgress = 1f
            return target
        }
        if (target != currentTo) {
            transitionFromWeather = WeatherRenderMapper.interpolate(
                transitionFromWeather!!,
                currentTo,
                transitionProgress
            )
            transitionToWeather = target
            transitionProgress = 0f
        }
        if (transitionProgress < 1f) {
            transitionProgress = (transitionProgress + dt / 1.75f).coerceAtMost(1f)
            return WeatherRenderMapper.interpolate(
                transitionFromWeather!!,
                transitionToWeather!!,
                transitionProgress
            )
        }
        return transitionToWeather!!
    }

    fun setCustomLandscapeBitmap(bitmap: android.graphics.Bitmap?, maskBitmap: android.graphics.Bitmap? = null) {
        if (bitmap == null) {
            pendingCustomLandscape.getAndSet(null)?.recycle()
            pendingCustomLandscapeMask.getAndSet(null)?.recycle()
            clearCustomLandscapePending.set(true)
        } else {
            clearCustomLandscapePending.set(false)
            pendingCustomLandscape.getAndSet(bitmap)?.recycle()
            pendingCustomLandscapeMask.getAndSet(maskBitmap)?.recycle()
        }
    }

    fun resetFrameTiming() {
        resetTimingPending.set(true)
    }

    fun drawFrame(
        state: DayNightState,
        weather: WeatherRenderState = WeatherRenderState(),
        elapsedSec: Float
    ) {
        if (!surfaceValid) return
        if (resetTimingPending.getAndSet(false)) {
            lastElapsedSec = -1f
        }
        val rawDt = if (lastElapsedSec < 0f) {
            0f
        } else {
            (elapsedSec - lastElapsedSec).coerceAtLeast(0f)
        }
        val dt = if (lastElapsedSec < 0f) 1f / 60f else rawDt.coerceIn(0f, 0.05f)
        val snowDt = rawDt.coerceIn(0f, 0.10f)
        lastElapsedSec = elapsedSec
        cloudTimeSec += dt

        val activeWeather = resolveSmoothWeather(weather, dt)
        val useGlassDroplets = activeWeather.rainIntensity > 0.02f && ensureFbo()
        if (useGlassDroplets) {
            // Pass 1: Render landscape + secondary rain into FBO
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
            GLES20.glViewport(0, 0, fboWidth, fboHeight)
            drawScene(state, weather, elapsedSec, dt, snowDt)

            // Pass 2: Composite FBO texture onto screen
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
            drawFboBlit()

            // Pass 3: Foreground glass droplets with localized refraction
            drawGlassDroplets(weather.rainIntensity, dt)
        } else {
            drawScene(state, weather, elapsedSec, dt, snowDt)
        }
    }

    private fun drawScene(
        state: DayNightState,
        weather: WeatherRenderState,
        elapsedSec: Float,
        dt: Float,
        snowDt: Float
    ) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (clearCustomLandscapePending.getAndSet(false)) {
            if (customLandscapeTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(customLandscapeTexId), 0)
                customLandscapeTexId = 0
            }
            if (customLandscapeMaskTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(customLandscapeMaskTexId), 0)
                customLandscapeMaskTexId = 0
            }
        }
        val pendingBmp = pendingCustomLandscape.getAndSet(null)
        if (pendingBmp != null) {
            if (customLandscapeTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(customLandscapeTexId), 0)
                customLandscapeTexId = 0
            }
            customLandscapeAspect = pendingBmp.width.toFloat() / pendingBmp.height.coerceAtLeast(1).toFloat()
            val tex = IntArray(1)
            GLES20.glGenTextures(1, tex, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, pendingBmp, 0)
            val w = pendingBmp.width
            val h = pendingBmp.height
            pendingBmp.recycle()
            customLandscapeTexId = tex[0]
            android.util.Log.d("AtmosphereLandscape", "GL texture uploaded: texId=$customLandscapeTexId size=${w}x${h}")
        }
        val pendingMask = pendingCustomLandscapeMask.getAndSet(null)
        if (pendingMask != null) {
            if (customLandscapeMaskTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(customLandscapeMaskTexId), 0)
                customLandscapeMaskTexId = 0
            }
            val mTex = IntArray(1)
            GLES20.glGenTextures(1, mTex, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, mTex[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, pendingMask, 0)
            pendingMask.recycle()
            customLandscapeMaskTexId = mTex[0]
        }

        val hasPhotoBg = customLandscapeTexId != 0
        if (hasPhotoBg && weather.effectType != WeatherEffectType.SNOW) {
            drawSnowBackground(customLandscapeTexId, customLandscapeAspect, state.phase == DayPhase.NIGHT, 1f)
        }

        if (weather.effectType == WeatherEffectType.SNOW && snowBgTexIds[0] != 0) {
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val rot = advanceSnowBgRotation(nowMs, snowBgTexIds.size)
            if (rot.blendAlpha < 1f && rot.prevIndex != rot.currentIndex) {
                drawSnowBackground(snowBgTexIds[rot.prevIndex], snowBgAspects[rot.prevIndex], state.phase == DayPhase.NIGHT, 1f)
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                drawSnowBackground(snowBgTexIds[rot.currentIndex], snowBgAspects[rot.currentIndex], state.phase == DayPhase.NIGHT, rot.blendAlpha)
            } else {
                drawSnowBackground(snowBgTexIds[rot.currentIndex], snowBgAspects[rot.currentIndex], state.phase == DayPhase.NIGHT, 1f)
            }
            drawSnow(weather.snowIntensity, weather.windVelocity, elapsedSec, snowDt)
            return
        }

        if (!hasPhotoBg) {
            drawSky(state.skyTop, state.skyMid, state.skyBottom)
        }

        if (state.starAlpha > 0.02f && weather.cloudCoverage < 0.75f && weather.fogDensity < 0.4f) {
            val twinkle = 0.85f + 0.15f * sin(elapsedSec * 2.0f)
            drawStars(state.starAlpha * twinkle * (1f - weather.cloudCoverage * 0.8f))
        }

        if (shouldShowSun(state, weather)) {
            val sunAlpha = (1f - weather.sunDimFactor).coerceIn(0f, 1f)
            if (sunAlpha > 0.02f) {
                drawCelestialDisc(state.sunX, state.sunY, 0.24f, RgbColor(1.0f * sunAlpha, 0.86f * sunAlpha, 0.58f * sunAlpha))
                drawCelestialDisc(state.sunX, state.sunY, 0.12f, RgbColor(1.0f * sunAlpha, 0.95f * sunAlpha, 0.78f * sunAlpha))
            }
        }

        val showMoon = shouldShowMoon(state, weather)
        if (lastMoonVisibleDiag != showMoon) {
            lastMoonVisibleDiag = showMoon
            val skipReason = when {
                showMoon -> "none"
                !state.moonVisible -> "belowHorizon"
                weather.rainIntensity > 0.02f -> "rain"
                else -> "cloudCoverage"
            }
            android.util.Log.d(
                "AtmosphereMoon",
                "moonGate: show=$showMoon skip=$skipReason moonVisible=${state.moonVisible} x=${state.moonX} y=${state.moonY} illum=${state.moonIllumination} rain=${weather.rainIntensity} cloud=${weather.cloudCoverage}"
            )
        }
        if (showMoon) {
            drawMoonDisc(state.moonX, state.moonY, 0.10f, state.moonIllumination, state.moonIsWaxing)
        }

        if (weather.cloudCoverage > 0.05f && !(hasPhotoBg && customLandscapeMaskTexId == 0)) {
            drawClouds(state, weather, elapsedSec, dt)
        }

        val fogBlend = (1f - kotlin.math.exp(-2.4f * dt.coerceIn(0f, 0.1f))).coerceIn(0f, 1f)
        smoothedFogDensity = if (smoothedFogDensity < 0f) {
            weather.fogDensity
        } else {
            smoothedFogDensity + (weather.fogDensity - smoothedFogDensity) * fogBlend
        }

        if (!hasPhotoBg) {
            drawMountainLayer(farMountainBuffer, mountainVertexCount, state.farMountain, state, weather, snowLine = 0.62f)
        }
        if (smoothedFogDensity > 0.02f) {
            drawFogPass(state, weather, smoothedFogDensity * 0.45f, bandCenter = 0.38f, bandSpread = 0.32f, elapsedSec = elapsedSec * 0.008f)
        }
        if (!hasPhotoBg) {
            drawMountainLayer(midMountainBuffer, mountainVertexCount, state.midMountain, state, weather, snowLine = 0.72f)
        }
        if (smoothedFogDensity > 0.02f) {
            drawFogPass(state, weather, smoothedFogDensity * 0.55f, bandCenter = 0.28f, bandSpread = 0.28f, elapsedSec = elapsedSec * 0.012f)
        }
        if (!hasPhotoBg) {
            drawMountainLayer(nearMountainBuffer, mountainVertexCount, state.nearMountain, state, weather, snowLine = 0.82f)
        }

        if (smoothedFogDensity > 0.02f) {
            drawFogPass(state, weather, smoothedFogDensity * 0.65f, bandCenter = 0.16f, bandSpread = 0.24f, elapsedSec = elapsedSec * 0.016f)
        }

        if (weather.rainIntensity > 0.02f) {
            drawRain(weather.rainIntensity, weather.windVelocity, dt)
        }

        if (weather.snowIntensity > 0.02f) {
            drawSnow(weather.snowIntensity, weather.windVelocity, elapsedSec, snowDt)
        }
    }

    private fun drawFboBlit() {
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(blitProgram)
        val posHandle = GLES20.glGetAttribLocation(blitProgram, "aPosition")
        val texHandle = GLES20.glGetUniformLocation(blitProgram, "uBgTex")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexId)
        GLES20.glUniform1i(texHandle, 0)

        discBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun drawGlassDroplets(rainIntensity: Float, dt: Float) {
        val maxStationary = 42
        val maxMoving = maxGlassDroplets - maxStationary
        val activeStationary = (maxStationary * rainIntensity).toInt().coerceIn(0, maxStationary)
        val activeMoving = (maxMoving * rainIntensity).toInt().coerceIn(1, maxMoving)
        if (activeStationary == 0 && activeMoving == 0) return

        val frameScale = dt * 60f
        // Update moving droplets (indices 42 until 42 + activeMoving)
        for (i in maxStationary until maxStationary + activeMoving) {
            if (!dropletActive[i]) {
                dropletActive[i] = true
                dropletX[i] = Random.nextFloat() * 1.9f - 0.95f
                dropletY[i] = 1.05f
                dropletRadius[i] = 0.017f + Random.nextFloat() * 0.013f
                dropletSpeed[i] = 0.0018f + Random.nextFloat() * 0.0035f
            }
            dropletY[i] -= dropletSpeed[i] * frameScale
            if (dropletY[i] < -1.05f) {
                dropletY[i] = 1.05f
                dropletX[i] = Random.nextFloat() * 1.9f - 0.95f
                dropletRadius[i] = 0.017f + Random.nextFloat() * 0.013f
                // Recycle up to 1 merged stationary slot when a moving drop completes its fall
                for (s in 0 until activeStationary) {
                    if (!dropletActive[s]) {
                        dropletActive[s] = true
                        dropletX[s] = Random.nextFloat() * 1.9f - 0.95f
                        dropletY[s] = Random.nextFloat() * 1.9f - 0.95f
                        dropletRadius[s] = 0.008f + Random.nextFloat() * 0.008f
                        break
                    }
                }
            }
        }

        // Zero-allocation droplet merging (merged stationary droplets stay inactive until recycled)
        for (i in maxStationary until maxStationary + activeMoving) {
            if (!dropletActive[i]) continue
            for (j in 0 until activeStationary) {
                if (!dropletActive[j]) continue
                val dx = dropletX[i] - dropletX[j]
                val dy = dropletY[i] - dropletY[j]
                val rSum = dropletRadius[i] + dropletRadius[j]
                if (dx * dx + dy * dy < rSum * rSum) {
                    dropletRadius[i] = min(0.038f, sqrt(dropletRadius[i] * dropletRadius[i] + dropletRadius[j] * dropletRadius[j]))
                    dropletActive[j] = false
                }
            }
        }

        var drawnCount = 0
        for (i in 0 until activeStationary) {
            if (!dropletActive[i]) continue
            drawnCount = writeDropletQuad(i, drawnCount)
        }
        for (i in maxStationary until maxStationary + activeMoving) {
            if (!dropletActive[i]) continue
            drawnCount = writeDropletQuad(i, drawnCount)
        }
        if (drawnCount == 0) return

        drawDropletTrails(maxStationary, activeMoving)

        dropletBuffer.clear()
        dropletBuffer.put(dropletVertices, 0, drawnCount * 30)
        dropletBuffer.position(0)

        GLES20.glUseProgram(dropletProgram)
        val posHandle = GLES20.glGetAttribLocation(dropletProgram, "aPosition")
        val localHandle = GLES20.glGetAttribLocation(dropletProgram, "aLocalUv")
        val radiusHandle = GLES20.glGetAttribLocation(dropletProgram, "aRadius")
        val texHandle = GLES20.glGetUniformLocation(dropletProgram, "uBgTex")
        val aspectHandle = GLES20.glGetUniformLocation(dropletProgram, "uAspect")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexId)
        GLES20.glUniform1i(texHandle, 0)
        GLES20.glUniform1f(aspectHandle, aspectRatio)

        dropletBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 20, dropletBuffer)

        dropletBuffer.position(2)
        GLES20.glEnableVertexAttribArray(localHandle)
        GLES20.glVertexAttribPointer(localHandle, 2, GLES20.GL_FLOAT, false, 20, dropletBuffer)

        dropletBuffer.position(4)
        GLES20.glEnableVertexAttribArray(radiusHandle)
        GLES20.glVertexAttribPointer(radiusHandle, 1, GLES20.GL_FLOAT, false, 20, dropletBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, drawnCount * 6)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(localHandle)
        GLES20.glDisableVertexAttribArray(radiusHandle)
    }

    private fun drawDropletTrails(maxStationary: Int, activeMoving: Int) {
        var trailCount = 0
        for (i in maxStationary until maxStationary + activeMoving) {
            if (!dropletActive[i]) continue
            if (trailCount >= 22) break
            val rY = dropletRadius[i]
            val rXNear = (rY / aspectRatio.coerceAtLeast(0.25f)) * 0.24f
            val rXFar = rXNear * 0.25f
            val cx = dropletX[i]
            val cy = dropletY[i] + rY * 0.6f
            val speedFactor = ((dropletSpeed[i] - 0.0018f) / 0.0035f).coerceIn(0f, 1f)
            val trailLen = rY * (1.8f + speedFactor * 1.8f)
            val vIdx = trailCount * 24

            trailVertices[vIdx] = cx - rXFar; trailVertices[vIdx + 1] = cy + trailLen
            trailVertices[vIdx + 2] = -1f; trailVertices[vIdx + 3] = 1f
            trailVertices[vIdx + 4] = cx - rXNear; trailVertices[vIdx + 5] = cy
            trailVertices[vIdx + 6] = -1f; trailVertices[vIdx + 7] = 0f
            trailVertices[vIdx + 8] = cx + rXFar; trailVertices[vIdx + 9] = cy + trailLen
            trailVertices[vIdx + 10] = 1f; trailVertices[vIdx + 11] = 1f

            trailVertices[vIdx + 12] = cx + rXFar; trailVertices[vIdx + 13] = cy + trailLen
            trailVertices[vIdx + 14] = 1f; trailVertices[vIdx + 15] = 1f
            trailVertices[vIdx + 16] = cx - rXNear; trailVertices[vIdx + 17] = cy
            trailVertices[vIdx + 18] = -1f; trailVertices[vIdx + 19] = 0f
            trailVertices[vIdx + 20] = cx + rXNear; trailVertices[vIdx + 21] = cy
            trailVertices[vIdx + 22] = 1f; trailVertices[vIdx + 23] = 0f
            trailCount++
        }
        if (trailCount == 0) return

        trailBuffer.clear()
        trailBuffer.put(trailVertices, 0, trailCount * 24)

        GLES20.glUseProgram(trailProgram)
        val posHandle = GLES20.glGetAttribLocation(trailProgram, "aPosition")
        val uvHandle = GLES20.glGetAttribLocation(trailProgram, "aUv")

        trailBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 16, trailBuffer)

        trailBuffer.position(2)
        GLES20.glEnableVertexAttribArray(uvHandle)
        GLES20.glVertexAttribPointer(uvHandle, 2, GLES20.GL_FLOAT, false, 16, trailBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, trailCount * 6)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(uvHandle)
    }

    private fun writeDropletQuad(i: Int, drawnCount: Int): Int {
        val rY = dropletRadius[i]
        val rX = rY / aspectRatio.coerceAtLeast(0.25f)
        val cx = dropletX[i]
        val cy = dropletY[i]
        val vIdx = drawnCount * 30
        dropletVertices[vIdx] = cx - rX; dropletVertices[vIdx + 1] = cy + rY; dropletVertices[vIdx + 2] = -1f; dropletVertices[vIdx + 3] = 1f; dropletVertices[vIdx + 4] = rY
        dropletVertices[vIdx + 5] = cx - rX; dropletVertices[vIdx + 6] = cy - rY; dropletVertices[vIdx + 7] = -1f; dropletVertices[vIdx + 8] = -1f; dropletVertices[vIdx + 9] = rY
        dropletVertices[vIdx + 10] = cx + rX; dropletVertices[vIdx + 11] = cy + rY; dropletVertices[vIdx + 12] = 1f; dropletVertices[vIdx + 13] = 1f; dropletVertices[vIdx + 14] = rY
        dropletVertices[vIdx + 15] = cx + rX; dropletVertices[vIdx + 16] = cy + rY; dropletVertices[vIdx + 17] = 1f; dropletVertices[vIdx + 18] = 1f; dropletVertices[vIdx + 19] = rY
        dropletVertices[vIdx + 20] = cx - rX; dropletVertices[vIdx + 21] = cy - rY; dropletVertices[vIdx + 22] = -1f; dropletVertices[vIdx + 23] = -1f; dropletVertices[vIdx + 24] = rY
        dropletVertices[vIdx + 25] = cx + rX; dropletVertices[vIdx + 26] = cy - rY; dropletVertices[vIdx + 27] = 1f; dropletVertices[vIdx + 28] = -1f; dropletVertices[vIdx + 29] = rY
        return drawnCount + 1
    }

    private fun drawClouds(state: DayNightState, weather: WeatherRenderState, elapsedSec: Float, dt: Float) {
        val posHandle = GLES20.glGetAttribLocation(cloudProgram, "aPosition")
        val timeHandle = GLES20.glGetUniformLocation(cloudProgram, "uTime")
        val coverageHandle = GLES20.glGetUniformLocation(cloudProgram, "uCoverage")
        val overcastHandle = GLES20.glGetUniformLocation(cloudProgram, "uOvercast")
        val aspectHandle = GLES20.glGetUniformLocation(cloudProgram, "uAspect")
        val vRangeHandle = GLES20.glGetUniformLocation(cloudProgram, "uVertRange")
        val scaleHandle = GLES20.glGetUniformLocation(cloudProgram, "uScale")
        val stretchXHandle = GLES20.glGetUniformLocation(cloudProgram, "uStretchX")
        val densityHandle = GLES20.glGetUniformLocation(cloudProgram, "uDensity")
        val softnessHandle = GLES20.glGetUniformLocation(cloudProgram, "uSoftness")
        val opacityHandle = GLES20.glGetUniformLocation(cloudProgram, "uOpacity")
        val warpAmpHandle = GLES20.glGetUniformLocation(cloudProgram, "uWarpAmp")
        val layerTypeHandle = GLES20.glGetUniformLocation(cloudProgram, "uLayerType")
        val hiColorHandle = GLES20.glGetUniformLocation(cloudProgram, "uHighlightColor")
        val midColorHandle = GLES20.glGetUniformLocation(cloudProgram, "uMidtoneColor")
        val shColorHandle = GLES20.glGetUniformLocation(cloudProgram, "uShadowColor")
        val sunDirHandle = GLES20.glGetUniformLocation(cloudProgram, "uSunDir")
        val skyAmbientHandle = GLES20.glGetUniformLocation(cloudProgram, "uSkyAmbient")
        val useTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uUseTextures")
        val useLutHandle = GLES20.glGetUniformLocation(cloudProgram, "uUseLut")
        val baseTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudBaseTex")
        val wispyTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudWispyTex")
        val lutTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudLutTex")
        val useMaskHandle = GLES20.glGetUniformLocation(cloudProgram, "uUseSkyMask")
        val maskTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uSkyMaskTex")
        val maskScaleHandle = GLES20.glGetUniformLocation(cloudProgram, "uMaskUvScale")

        val targetCoverage = weather.cloudCoverage.coerceIn(0f, 1f)
        val targetOvercast = precipitationOvercastFactor(weather)
        if (smoothedCloudCoverage < 0f) {
            smoothedCloudCoverage = targetCoverage
            smoothedOvercast = targetOvercast
        } else {
            val blend = (1f - kotlin.math.exp(-2.4f * dt)).coerceIn(0f, 1f)
            smoothedCloudCoverage += (targetCoverage - smoothedCloudCoverage) * blend
            smoothedOvercast += (targetOvercast - smoothedOvercast) * blend
        }
        val effectiveCoverage = smoothedCloudCoverage.coerceIn(0f, 1f)
        val overcast = smoothedOvercast.coerceIn(0f, 1f)
        val targetDirSign = windDirectionToHorizontalComponent(weather.windDirectionDeg)
        val dirBlend = (1f - kotlin.math.exp(-1.5f * dt)).coerceIn(0f, 1f)
        smoothedWindDirSign += (targetDirSign - smoothedWindDirSign) * dirBlend
        val effectiveDir = if (kotlin.math.abs(smoothedWindDirSign) < 0.35f) {
            if (smoothedWindDirSign < 0f) -0.35f else 0.35f
        } else {
            smoothedWindDirSign
        }
        val windScale = (weather.windVelocity / 0.15f).coerceIn(0.6f, 2.2f) * effectiveDir

        val isNight = state.starAlpha > 0.4f
        val isWarmSun = !isNight && (
            state.phase == DayPhase.DAWN ||
                state.phase == DayPhase.SUNRISE ||
                state.phase == DayPhase.SUNSET ||
                state.phase == DayPhase.TWILIGHT
            )
        val palette = cloudPaletteForPhase(state.phase)
        val dayHiR = palette.hiR; val dayHiG = palette.hiG; val dayHiB = palette.hiB
        val dayMidR = palette.midR; val dayMidG = palette.midG; val dayMidB = palette.midB
        val dayShR = palette.shR; val dayShG = palette.shG; val dayShB = palette.shB

        val nightHiR = 0.34f; val nightHiG = 0.39f; val nightHiB = 0.52f
        val nightMidR = 0.24f; val nightMidG = 0.28f; val nightMidB = 0.39f
        val nightShR = 0.15f; val nightShG = 0.18f; val nightShB = 0.26f

        val rainHiR = if (isNight) 0.22f else 0.72f
        val rainHiG = if (isNight) 0.26f else 0.77f
        val rainHiB = if (isNight) 0.35f else 0.85f
        val rainShR = if (isNight) 0.07f else 0.12f
        val rainShG = if (isNight) 0.09f else 0.15f
        val rainShB = if (isNight) 0.14f else 0.23f

        val baseHiR = if (isNight) nightHiR else dayHiR
        val baseHiG = if (isNight) nightHiG else dayHiG
        val baseHiB = if (isNight) nightHiB else dayHiB
        val baseMidR = if (isNight) nightMidR else dayMidR
        val baseMidG = if (isNight) nightMidG else dayMidG
        val baseMidB = if (isNight) nightMidB else dayMidB
        val baseShR = if (isNight) nightShR else dayShR
        val baseShG = if (isNight) nightShG else dayShG
        val baseShB = if (isNight) nightShB else dayShB

        val hiR = baseHiR + (rainHiR - baseHiR) * overcast
        val hiG = baseHiG + (rainHiG - baseHiG) * overcast
        val hiB = baseHiB + (rainHiB - baseHiB) * overcast
        val midR = baseMidR + ((rainHiR + rainShR) * 0.5f - baseMidR) * overcast
        val midG = baseMidG + ((rainHiG + rainShG) * 0.5f - baseMidG) * overcast
        val midB = baseMidB + ((rainHiB + rainShB) * 0.5f - baseMidB) * overcast
        val shR = baseShR + (rainShR - baseShR) * overcast
        val shG = baseShG + (rainShG - baseShG) * overcast
        val shB = baseShB + (rainShB - baseShB) * overcast

        GLES20.glUseProgram(cloudProgram)
        val hasTextures = cloudBaseTexId != 0 && cloudWispyTexId != 0
        GLES20.glUniform1i(useTexHandle, if (hasTextures) 1 else 0)
        if (hasTextures) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, cloudBaseTexId)
            GLES20.glUniform1i(baseTexHandle, 0)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, cloudWispyTexId)
            GLES20.glUniform1i(wispyTexHandle, 1)
        }
        val useLut = cloudLutTexId != 0 && !isNight && !isWarmSun && overcast < 0.1f
        GLES20.glUniform1i(useLutHandle, if (useLut) 1 else 0)
        if (useLut) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, cloudLutTexId)
            GLES20.glUniform1i(lutTexHandle, 2)
        }

        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)

        GLES20.glUniform1f(coverageHandle, effectiveCoverage)
        GLES20.glUniform1f(overcastHandle, overcast)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform3f(hiColorHandle, hiR, hiG, hiB)
        GLES20.glUniform3f(midColorHandle, midR, midG, midB)
        GLES20.glUniform3f(shColorHandle, shR, shG, shB)
        val rawSunX = if (state.sunVisible) state.sunX else 0.3f
        val rawSunY = if (state.sunVisible) state.sunY.coerceAtLeast(0.15f) else 0.85f
        val sunLen = sqrt(rawSunX * rawSunX + rawSunY * rawSunY).coerceAtLeast(0.001f)
        GLES20.glUniform2f(sunDirHandle, rawSunX / sunLen, rawSunY / sunLen)
        GLES20.glUniform3f(skyAmbientHandle, state.skyMid.r, state.skyMid.g, state.skyMid.b)

        val photoBg = customLandscapeTexId != 0
        // Layer 1: high_cirrus
        GLES20.glUniform1i(layerTypeHandle, 0)
        GLES20.glUniform2f(vRangeHandle, 0.68f, 0.92f)
        GLES20.glUniform1f(scaleHandle, 3.2f)
        GLES20.glUniform1f(stretchXHandle, 2.4f)
        GLES20.glUniform1f(densityHandle, 0.45f)
        GLES20.glUniform1f(softnessHandle, 0.25f)
        GLES20.glUniform1f(opacityHandle, if (photoBg) 0.32f else 0.42f)
        GLES20.glUniform1f(warpAmpHandle, 0.0f)
        GLES20.glUniform1f(timeHandle, cloudTimeSec * 0.018f * windScale)
        drawCloudBand(posHandle, 0.68f, 0.92f, overcast)

        // Layer 2: mid_cumulus_back
        val midMin = if (photoBg) 0.42f else 0.25f
        val midMax = if (photoBg) 0.78f else 0.65f
        GLES20.glUniform1i(layerTypeHandle, 1)
        GLES20.glUniform2f(vRangeHandle, midMin, midMax)
        GLES20.glUniform1f(scaleHandle, 2.1f)
        GLES20.glUniform1f(stretchXHandle, 1.0f)
        GLES20.glUniform1f(densityHandle, 0.58f)
        GLES20.glUniform1f(softnessHandle, 0.28f)
        GLES20.glUniform1f(opacityHandle, if (photoBg) 0.48f else 0.85f)
        GLES20.glUniform1f(warpAmpHandle, 0.06f)
        GLES20.glUniform1f(timeHandle, cloudTimeSec * 0.032f * windScale)
        drawCloudBand(posHandle, midMin, midMax, overcast)

        // Layer 3: front_cumulus_main
        val frontMin = if (photoBg) 0.34f else 0.0f
        val frontMax = if (photoBg) 0.72f else 0.58f
        GLES20.glUniform1i(layerTypeHandle, 1)
        GLES20.glUniform2f(vRangeHandle, frontMin, frontMax)
        GLES20.glUniform1f(scaleHandle, 1.65f)
        GLES20.glUniform1f(stretchXHandle, 1.0f)
        GLES20.glUniform1f(densityHandle, 0.68f)
        GLES20.glUniform1f(softnessHandle, 0.22f)
        GLES20.glUniform1f(opacityHandle, if (photoBg) 0.55f else 0.82f)
        GLES20.glUniform1f(warpAmpHandle, 0.08f)
        GLES20.glUniform1f(timeHandle, cloudTimeSec * 0.048f * windScale)
        drawCloudBand(posHandle, frontMin, frontMax, overcast)

        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawCloudBand(posHandle: Int, rawMin: Float, rawMax: Float, overcast: Float) {
        val vMin = (rawMin + (0.20f - rawMin) * overcast).coerceIn(0f, 1f)
        val vMax = if (overcast > 0.05f) 1.0f else rawMax.coerceIn(0f, 1f)
        val yMin = vMin * 2f - 1f
        val yMax = vMax * 2f - 1f
        cloudBandVertices[0] = -1f; cloudBandVertices[1] = yMax
        cloudBandVertices[2] = -1f; cloudBandVertices[3] = yMin
        cloudBandVertices[4] = 1f; cloudBandVertices[5] = yMax
        cloudBandVertices[6] = 1f; cloudBandVertices[7] = yMin
        cloudBandBuffer.clear()
        cloudBandBuffer.put(cloudBandVertices)
        cloudBandBuffer.position(0)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, cloudBandBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun drawMoonDisc(cx: Float, cy: Float, radius: Float, illumination: Float, isWaxing: Boolean) {
        val rx = radius / aspectRatio.coerceAtLeast(0.25f)
        val ry = radius
        moonVertices[0] = cx - rx; moonVertices[1] = cy + ry
        moonVertices[2] = cx - rx; moonVertices[3] = cy - ry
        moonVertices[4] = cx + rx; moonVertices[5] = cy + ry
        moonVertices[6] = cx + rx; moonVertices[7] = cy - ry
        moonBuffer.clear()
        moonBuffer.put(moonVertices)
        moonBuffer.position(0)

        GLES20.glUseProgram(moonProgram)
        val posHandle = GLES20.glGetAttribLocation(moonProgram, "aPosition")
        val centerHandle = GLES20.glGetUniformLocation(moonProgram, "uCenter")
        val radiusHandle = GLES20.glGetUniformLocation(moonProgram, "uRadius")
        val aspectHandle = GLES20.glGetUniformLocation(moonProgram, "uAspect")
        val illumHandle = GLES20.glGetUniformLocation(moonProgram, "uIllumination")
        val waxingHandle = GLES20.glGetUniformLocation(moonProgram, "uWaxing")
        val texHandle = GLES20.glGetUniformLocation(moonProgram, "uMoonTex")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, moonTexId)
        GLES20.glUniform1i(texHandle, 0)

        moonBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, moonBuffer)
        GLES20.glUniform2f(centerHandle, cx, cy)
        GLES20.glUniform1f(radiusHandle, radius)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform1f(illumHandle, illumination.coerceIn(0f, 1f))
        GLES20.glUniform1f(waxingHandle, if (isWaxing) 1.0f else -1.0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
        if (!moonDrawLogged) {
            moonDrawLogged = true
            val drawErr = GLES20.glGetError()
            android.util.Log.d(
                "AtmosphereMoon",
                "drawMoonDisc: prog=$moonProgram pos=$posHandle center=$centerHandle rad=$radiusHandle asp=$aspectHandle illum=$illumHandle wax=$waxingHandle glErr=$drawErr"
            )
        }
    }

    private fun drawFogPass(
        state: DayNightState,
        weather: WeatherRenderState,
        density: Float,
        bandCenter: Float,
        bandSpread: Float,
        elapsedSec: Float
    ) {
        if (fogProgram == 0) return
        val fogColor = fogColorForPhase(state.phase, weather.effectType == WeatherEffectType.THUNDERSTORM)
        GLES20.glUseProgram(fogProgram)
        val posHandle = GLES20.glGetAttribLocation(fogProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(fogProgram, "uFogColor")
        val densityHandle = GLES20.glGetUniformLocation(fogProgram, "uDensity")
        val timeHandle = GLES20.glGetUniformLocation(fogProgram, "uTime")
        val centerHandle = GLES20.glGetUniformLocation(fogProgram, "uBandCenter")
        val spreadHandle = GLES20.glGetUniformLocation(fogProgram, "uBandSpread")
        val texHandle = GLES20.glGetUniformLocation(fogProgram, "uCloudWispyTex")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, cloudWispyTexId)
        GLES20.glUniform1i(texHandle, 0)
        GLES20.glUniform3f(colorHandle, fogColor.r, fogColor.g, fogColor.b)
        GLES20.glUniform1f(densityHandle, density.coerceIn(0f, 0.72f))
        GLES20.glUniform1f(timeHandle, elapsedSec)
        GLES20.glUniform1f(centerHandle, bandCenter)
        GLES20.glUniform1f(spreadHandle, bandSpread)

        discBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawRain(intensity: Float, windVelocity: Float, dt: Float) {
        val activeTotal = (maxRainDrops * intensity).toInt().coerceIn(12, maxRainDrops)
        val (bgCount, midCount, fgCount) = rainLayerCounts(activeTotal)

        drawRainLayer(0, bgCount, halfWidth = 0.0024f, alpha = 0.26f, windVelocity = windVelocity * 0.60f, dt = dt)
        drawRainLayer(40, midCount, halfWidth = 0.0038f, alpha = 0.40f, windVelocity = windVelocity * 0.90f, dt = dt)
        drawRainLayer(80, fgCount, halfWidth = 0.0054f, alpha = 0.56f, windVelocity = windVelocity * 1.20f, dt = dt)
    }

    private fun drawRainLayer(
        startIdx: Int,
        count: Int,
        halfWidth: Float,
        alpha: Float,
        windVelocity: Float,
        dt: Float
    ) {
        if (count <= 0) return
        val baseWindDx = (windVelocity * 0.018f).coerceIn(-0.025f, 0.025f)
        val frameScale = dt * 39f
        for (k in 0 until count) {
            val i = startIdx + k
            val dropDx = baseWindDx * rainSlantJitter[i]
            val safeLen = rainLength[i].coerceAtLeast(0.001f)
            val dyMove = rainSpeed[i] * frameScale
            val dxMove = dyMove * (dropDx / safeLen)
            rainY[i] -= dyMove
            rainX[i] += dxMove
            if (rainX[i] > 1.05f) {
                rainX[i] -= 2.1f
            } else if (rainX[i] < -1.05f) {
                rainX[i] += 2.1f
            }
            if (rainY[i] < -1.05f) {
                rainY[i] = 1.05f
                rainX[i] = Random.nextFloat() * 2f - 1f
            }
            val x0 = rainX[i]
            val y0 = rainY[i]
            val x1 = x0 + dropDx
            val y1 = y0 - rainLength[i]
            val botHalfW = halfWidth * rainWidthJitter[i]
            val topHalfW = botHalfW * 0.45f
            val vIdx = k * 18
            // Triangle 1 (tapered top -> wider bottom) with vertical progress
            rainVertices[vIdx] = x0 - topHalfW
            rainVertices[vIdx + 1] = y0
            rainVertices[vIdx + 2] = 0f
            rainVertices[vIdx + 3] = x1 - botHalfW
            rainVertices[vIdx + 4] = y1
            rainVertices[vIdx + 5] = 1f
            rainVertices[vIdx + 6] = x0 + topHalfW
            rainVertices[vIdx + 7] = y0
            rainVertices[vIdx + 8] = 0f
            // Triangle 2
            rainVertices[vIdx + 9] = x0 + topHalfW
            rainVertices[vIdx + 10] = y0
            rainVertices[vIdx + 11] = 0f
            rainVertices[vIdx + 12] = x1 - botHalfW
            rainVertices[vIdx + 13] = y1
            rainVertices[vIdx + 14] = 1f
            rainVertices[vIdx + 15] = x1 + botHalfW
            rainVertices[vIdx + 16] = y1
            rainVertices[vIdx + 17] = 1f
        }
        rainBuffer.clear()
        rainBuffer.put(rainVertices, 0, count * 18)
        rainBuffer.position(0)

        GLES20.glUseProgram(rainProgram)
        val posHandle = GLES20.glGetAttribLocation(rainProgram, "aPosition")
        val progHandle = GLES20.glGetAttribLocation(rainProgram, "aProgress")
        val colorHandle = GLES20.glGetUniformLocation(rainProgram, "uColor")

        rainBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 12, rainBuffer)

        rainBuffer.position(2)
        GLES20.glEnableVertexAttribArray(progHandle)
        GLES20.glVertexAttribPointer(progHandle, 1, GLES20.GL_FLOAT, false, 12, rainBuffer)

        GLES20.glUniform4f(colorHandle, 0.78f, 0.88f, 1.0f, alpha)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count * 6)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(progHandle)
    }

    private fun drawSnow(intensity: Float, windVelocity: Float, elapsedSec: Float, snowDt: Float) {
        if (!snowInitialized) {
            for (i in 0 until maxSnowFlakes) {
                snowBaseX[i] = snowX[i] - sin(elapsedSec * 1.8f + snowPhase[i]) * 0.04f
            }
            snowInitialized = true
        }
        val activeCount = (maxSnowFlakes * intensity).toInt().coerceIn(10, maxSnowFlakes)
        val frameScale = snowFrameScale(snowDt)
        for (i in 0 until activeCount) {
            snowY[i] -= snowSpeed[i] * frameScale * 0.72f
            snowBaseX[i] += windVelocity * 0.008f * frameScale
            if (snowBaseX[i] > 1.08f) {
                snowBaseX[i] -= 2.16f
            } else if (snowBaseX[i] < -1.08f) {
                snowBaseX[i] += 2.16f
            }
            if (snowY[i] < -1.05f) {
                snowY[i] = 1.05f
                snowBaseX[i] = Random.nextFloat() * 2f - 1f
            }
            val swayAmp = 0.03f + 0.025f * snowDepth[i]
            snowX[i] = snowBaseX[i] + sin(elapsedSec * (1.5f + 0.5f * snowDepth[i]) + snowPhase[i]) * swayAmp
            val idx = i * 5
            snowVertices[idx] = snowX[i]
            snowVertices[idx + 1] = snowY[i]
            snowVertices[idx + 2] = snowSize[i]
            snowVertices[idx + 3] = snowAlpha[i]
            snowVertices[idx + 4] = snowPhase[i]
        }
        snowBuffer.clear()
        snowBuffer.put(snowVertices, 0, activeCount * 5)
        snowBuffer.position(0)

        GLES20.glUseProgram(snowProgram)
        val posHandle = GLES20.glGetAttribLocation(snowProgram, "aPosition")
        val sizeHandle = GLES20.glGetAttribLocation(snowProgram, "aSize")
        val alphaHandle = GLES20.glGetAttribLocation(snowProgram, "aAlpha")
        val phaseHandle = GLES20.glGetAttribLocation(snowProgram, "aPhase")

        snowBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 20, snowBuffer)

        snowBuffer.position(2)
        GLES20.glEnableVertexAttribArray(sizeHandle)
        GLES20.glVertexAttribPointer(sizeHandle, 1, GLES20.GL_FLOAT, false, 20, snowBuffer)

        snowBuffer.position(3)
        GLES20.glEnableVertexAttribArray(alphaHandle)
        GLES20.glVertexAttribPointer(alphaHandle, 1, GLES20.GL_FLOAT, false, 20, snowBuffer)

        snowBuffer.position(4)
        GLES20.glEnableVertexAttribArray(phaseHandle)
        GLES20.glVertexAttribPointer(phaseHandle, 1, GLES20.GL_FLOAT, false, 20, snowBuffer)

        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, activeCount)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(sizeHandle)
        GLES20.glDisableVertexAttribArray(alphaHandle)
        GLES20.glDisableVertexAttribArray(phaseHandle)
    }

    private fun loadSnowBgTextures() {
        val resIds = intArrayOf(
            R.drawable.snow_bg_1,
            R.drawable.snow_bg_2,
            R.drawable.snow_bg_3,
            R.drawable.snow_bg_4
        )
        for (i in resIds.indices) {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            val bmp = BitmapFactory.decodeResource(context.resources, resIds[i], opts) ?: continue
            snowBgAspects[i] = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
            val tex = IntArray(1)
            GLES20.glGenTextures(1, tex, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            bmp.recycle()
            snowBgTexIds[i] = tex[0]
        }
    }

    private fun drawSnowBackground(texId: Int, texAspect: Float, isNight: Boolean, alpha: Float = 1f) {
        if (bgTexProgram == 0 || texId == 0) return
        val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
        var scaleX = 1f
        var scaleY = 1f
        if (screenAspect > texAspect) {
            scaleY = texAspect / screenAspect
        } else {
            scaleX = screenAspect / texAspect
        }

        GLES20.glUseProgram(bgTexProgram)
        val posHandle = GLES20.glGetAttribLocation(bgTexProgram, "aPosition")
        val texHandle = GLES20.glGetUniformLocation(bgTexProgram, "uTex")
        val uvScaleHandle = GLES20.glGetUniformLocation(bgTexProgram, "uUvScale")
        val tintHandle = GLES20.glGetUniformLocation(bgTexProgram, "uTint")
        val alphaHandle = GLES20.glGetUniformLocation(bgTexProgram, "uAlpha")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glUniform1i(texHandle, 0)
        GLES20.glUniform2f(uvScaleHandle, scaleX, scaleY)
        if (isNight) {
            GLES20.glUniform3f(tintHandle, 0.42f, 0.48f, 0.60f)
        } else {
            GLES20.glUniform3f(tintHandle, 1.0f, 1.0f, 1.0f)
        }
        GLES20.glUniform1f(alphaHandle, alpha)

        discBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawSky(top: RgbColor, mid: RgbColor, bottom: RgbColor) {
        GLES20.glUseProgram(skyProgram)
        val posHandle = GLES20.glGetAttribLocation(skyProgram, "aPosition")
        val factorHandle = GLES20.glGetAttribLocation(skyProgram, "aFactor")
        val topHandle = GLES20.glGetUniformLocation(skyProgram, "uTopColor")
        val midHandle = GLES20.glGetUniformLocation(skyProgram, "uMidColor")
        val bottomHandle = GLES20.glGetUniformLocation(skyProgram, "uBottomColor")

        skyBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 12, skyBuffer)

        skyBuffer.position(2)
        GLES20.glEnableVertexAttribArray(factorHandle)
        GLES20.glVertexAttribPointer(factorHandle, 1, GLES20.GL_FLOAT, false, 12, skyBuffer)

        GLES20.glUniform3f(topHandle, top.r, top.g, top.b)
        GLES20.glUniform3f(midHandle, mid.r, mid.g, mid.b)
        GLES20.glUniform3f(bottomHandle, bottom.r, bottom.g, bottom.b)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(factorHandle)
    }

    private fun drawStars(alpha: Float) {
        GLES20.glUseProgram(solidProgram)
        val posHandle = GLES20.glGetAttribLocation(solidProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(solidProgram, "uColor")

        starBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, starBuffer)
        GLES20.glUniform4f(colorHandle, 1f, 1f, 1f, alpha.coerceIn(0f, 1f))
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, 80)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawCelestialDisc(cx: Float, cy: Float, radius: Float, color: RgbColor) {
        GLES20.glUseProgram(discProgram)
        val posHandle = GLES20.glGetAttribLocation(discProgram, "aPosition")
        val centerHandle = GLES20.glGetUniformLocation(discProgram, "uCenter")
        val radiusHandle = GLES20.glGetUniformLocation(discProgram, "uRadius")
        val aspectHandle = GLES20.glGetUniformLocation(discProgram, "uAspect")
        val colorHandle = GLES20.glGetUniformLocation(discProgram, "uColor")

        discBuffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)

        GLES20.glUniform2f(centerHandle, cx, cy)
        GLES20.glUniform1f(radiusHandle, radius)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform3f(colorHandle, color.r, color.g, color.b)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawMountainLayer(
        buffer: FloatBuffer,
        vertexCount: Int,
        color: RgbColor,
        state: DayNightState,
        weather: WeatherRenderState,
        snowLine: Float
    ) {
        if (mountainProgram == 0) return
        GLES20.glUseProgram(mountainProgram)
        val posHandle = GLES20.glGetAttribLocation(mountainProgram, "aPosition")
        val heightHandle = GLES20.glGetAttribLocation(mountainProgram, "aNormHeight")
        val slopeHandle = GLES20.glGetAttribLocation(mountainProgram, "aSlope")
        val baseColorHandle = GLES20.glGetUniformLocation(mountainProgram, "uBaseColor")
        val snowColorHandle = GLES20.glGetUniformLocation(mountainProgram, "uSnowColor")
        val sunDirHandle = GLES20.glGetUniformLocation(mountainProgram, "uSunDir")
        val snowLineHandle = GLES20.glGetUniformLocation(mountainProgram, "uSnowLine")
        val snowBoostHandle = GLES20.glGetUniformLocation(mountainProgram, "uSnowBoost")

        buffer.position(0)
        val useMask = customLandscapeMaskTexId != 0
        GLES20.glUniform1i(useMaskHandle, if (useMask) 1 else 0)
        if (useMask) {
            val screenAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1).toFloat()
            val scaleX = if (screenAspect > customLandscapeAspect) 1f else screenAspect / customLandscapeAspect
            val scaleY = if (screenAspect > customLandscapeAspect) customLandscapeAspect / screenAspect else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customLandscapeMaskTexId)
            GLES20.glUniform1i(maskTexHandle, 3)
            GLES20.glUniform2f(maskScaleHandle, scaleX, scaleY)
        }

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 16, buffer)

        buffer.position(2)
        GLES20.glEnableVertexAttribArray(heightHandle)
        GLES20.glVertexAttribPointer(heightHandle, 1, GLES20.GL_FLOAT, false, 16, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(slopeHandle)
        GLES20.glVertexAttribPointer(slopeHandle, 1, GLES20.GL_FLOAT, false, 16, buffer)

        val sunLen = kotlin.math.sqrt(state.sunX * state.sunX + state.sunY * state.sunY).coerceAtLeast(0.001f)
        val snowBoost = if (weather.effectType == WeatherEffectType.SNOW) (weather.snowIntensity * 0.20f).coerceIn(0f, 0.20f) else 0f
        val isNight = state.phase == DayPhase.NIGHT
        val snowR = if (isNight) 0.45f else 0.92f
        val snowG = if (isNight) 0.52f else 0.95f
        val snowB = if (isNight) 0.65f else 0.99f

        GLES20.glUniform3f(baseColorHandle, color.r, color.g, color.b)
        GLES20.glUniform3f(snowColorHandle, snowR, snowG, snowB)
        GLES20.glUniform2f(sunDirHandle, state.sunX / sunLen, state.sunY / sunLen)
        GLES20.glUniform1f(snowLineHandle, snowLine)
        GLES20.glUniform1f(snowBoostHandle, snowBoost)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, vertexCount)

        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(heightHandle)
        GLES20.glDisableVertexAttribArray(slopeHandle)
    }

    private fun buildProceduralMountainStrip(
        baseY: Float,
        minH: Float,
        maxH: Float,
        seed: Float,
        segments: Int
    ): FloatBuffer {
        val heights = generateMountainHeights(minH, maxH, seed, segments)
        val floats = FloatArray(heights.size * 8)
        val stepX = 2.0f / segments
        val span = (maxH - minH).coerceAtLeast(0.001f)
        for (i in heights.indices) {
            val x = -1.0f + i * stepX
            val h = heights[i]
            val normH = ((h - minH) / span).coerceIn(0f, 1f)
            val prevH = heights[(i - 1).coerceAtLeast(0)]
            val nextH = heights[(i + 1).coerceAtMost(heights.lastIndex)]
            val slope = ((nextH - prevH) / (2f * stepX)).coerceIn(-1f, 1f)
            val idx = i * 8
            floats[idx] = x
            floats[idx + 1] = h
            floats[idx + 2] = normH
            floats[idx + 3] = slope
            floats[idx + 4] = x
            floats[idx + 5] = baseY
            floats[idx + 6] = 0f
            floats[idx + 7] = 0f
        }
        return createFloatBuffer(floats)
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e("AtmosphereMoon", "Program link error: ${GLES20.glGetProgramInfoLog(program)}")
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compileStatus = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compileStatus, 0)
        if (compileStatus[0] == 0) {
            Log.e("HimalayanGlRenderer", "Shader compile error ($type): ${GLES20.glGetShaderInfoLog(shader)}")
        }
        return shader
    }

    internal data class SnowBgRotationState(
        val currentIndex: Int = 0,
        val prevIndex: Int = 0,
        val lastSwitchMs: Long = 0L,
        val transitionStartMs: Long = 0L,
        val blendAlpha: Float = 1f
    )

    companion object {
        internal fun shouldShowSun(state: DayNightState, weather: WeatherRenderState): Boolean {
            return state.sunVisible && weather.rainIntensity <= 0.02f && weather.cloudCoverage < 0.85f
        }

        internal fun shouldShowMoon(state: DayNightState, weather: WeatherRenderState): Boolean {
            return state.moonVisible && weather.rainIntensity <= 0.02f && weather.cloudCoverage < 0.85f
        }

        internal fun generateMountainHeights(
            minH: Float,
            maxH: Float,
            seed: Float,
            segments: Int = 64
        ): FloatArray {
            val count = segments.coerceAtLeast(8) + 1
            val heights = FloatArray(count)
            for (i in 0 until count) {
                val t = i.toFloat() / (count - 1).toFloat()
                val n1 = kotlin.math.sin(t * 7.2f + seed) * 0.5f + 0.5f
                val n2 = kotlin.math.sin(t * 16.5f + seed * 2.1f) * 0.5f + 0.5f
                val n3 = kotlin.math.sin(t * 37.0f + seed * 3.7f) * 0.5f + 0.5f
                val ridge = (n1 * 0.58f + n2 * 0.28f + n3 * 0.14f).coerceIn(0f, 1f)
                heights[i] = minH + ridge * (maxH - minH)
            }
            return heights
        }

        internal fun moonCosPhase(illumination: Float): Float =
            2f * illumination.coerceIn(0f, 1f) - 1f

        internal fun fogColorForPhase(phase: DayPhase, isThunderstorm: Boolean = false): RgbColor {
            val base = when (phase) {
                DayPhase.DAWN, DayPhase.MORNING -> RgbColor(0.76f, 0.83f, 0.91f)
                DayPhase.SUNRISE -> RgbColor(0.86f, 0.78f, 0.76f)
                DayPhase.AFTERNOON -> RgbColor(0.82f, 0.86f, 0.91f)
                DayPhase.GOLDEN_HOUR, DayPhase.SUNSET -> RgbColor(0.88f, 0.76f, 0.70f)
                DayPhase.TWILIGHT -> RgbColor(0.42f, 0.44f, 0.62f)
                DayPhase.NIGHT -> RgbColor(0.14f, 0.18f, 0.26f)
            }
            return if (isThunderstorm) {
                RgbColor(base.r * 0.55f, base.g * 0.55f, base.b * 0.60f)
            } else {
                base
            }
        }

        internal fun rainLayerCounts(activeTotal: Int): Triple<Int, Int, Int> {
            val total = activeTotal.coerceIn(0, 120)
            val bg = total / 3
            val mid = total / 3
            val fg = total - bg - mid
            return Triple(bg, mid, fg)
        }

        internal const val SNOW_BG_ROTATION_INTERVAL_MS = 15 * 60 * 1000L
        internal const val SNOW_BG_CROSSFADE_MS = 1500L

        private var snowBgRotationState = SnowBgRotationState()

        internal fun advanceSnowBgRotation(nowMs: Long, count: Int): SnowBgRotationState {
            snowBgRotationState = stepSnowBgRotation(snowBgRotationState, nowMs, count)
            return snowBgRotationState
        }

        internal fun stepSnowBgRotation(
            state: SnowBgRotationState,
            nowMs: Long,
            count: Int,
            intervalMs: Long = SNOW_BG_ROTATION_INTERVAL_MS,
            crossfadeMs: Long = SNOW_BG_CROSSFADE_MS
        ): SnowBgRotationState {
            if (count <= 1) return state.copy(currentIndex = 0, prevIndex = 0, blendAlpha = 1f)
            if (state.lastSwitchMs <= 0L) {
                return state.copy(lastSwitchMs = nowMs, transitionStartMs = 0L, blendAlpha = 1f)
            }
            val elapsedSinceSwitch = (nowMs - state.lastSwitchMs).coerceAtLeast(0L)
            var current = state.currentIndex.coerceIn(0, count - 1)
            var prev = state.prevIndex.coerceIn(0, count - 1)
            var lastSwitch = state.lastSwitchMs
            var transStart = state.transitionStartMs

            if (elapsedSinceSwitch >= intervalMs) {
                prev = current
                current = (current + 1) % count
                lastSwitch = nowMs
                transStart = nowMs
            }

            val alpha = if (transStart > 0L && crossfadeMs > 0L) {
                ((nowMs - transStart).toFloat() / crossfadeMs.toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }

            return SnowBgRotationState(
                currentIndex = current,
                prevIndex = prev,
                lastSwitchMs = lastSwitch,
                transitionStartMs = if (alpha >= 1f) 0L else transStart,
                blendAlpha = alpha
            )
        }

        internal fun snowFrameScale(dt: Float): Float {
            return dt.coerceIn(0f, 0.10f) * 60f
        }

        internal fun snowSizeForDepth(depth: Float): Float {
            val d = depth.coerceIn(0f, 1f)
            return 4.5f + d * 19.5f
        }

        internal fun snowAlphaForDepth(depth: Float): Float {
            val d = depth.coerceIn(0f, 1f)
            return 0.28f + d * 0.56f
        }

        internal fun snowSpeedForDepth(baseSpeed: Float, depth: Float): Float {
            val d = depth.coerceIn(0f, 1f)
            return baseSpeed * (0.60f + 0.75f * d)
        }

        internal fun snowInitialBaseX(snowX: Float, elapsedSec: Float, phase: Float): Float {
            return snowX - sin(elapsedSec * 1.8f + phase) * 0.04f
        }

        internal fun snowSwayOffset(elapsedSec: Float, phase: Float): Float {
            return sin(elapsedSec * 1.8f + phase) * 0.04f
        }

        internal fun wrapSnowBaseX(baseX: Float): Float {
            return when {
                baseX > 1.08f -> baseX - 2.16f
                baseX < -1.08f -> baseX + 2.16f
                else -> baseX
            }
        }

        internal fun snowWindDelta(windVelocity: Float, snowDt: Float): Float {
            return windVelocity * 0.008f * snowFrameScale(snowDt)
        }

        internal fun shouldRecycleSnow(snowY: Float): Boolean {
            return snowY < -1.05f
        }

        internal fun precipitationOvercastFactor(weather: WeatherRenderState): Float {
            return when (weather.effectType) {
                WeatherEffectType.THUNDERSTORM -> 1.0f
                WeatherEffectType.RAIN -> (0.65f + weather.rainIntensity * 0.30f).coerceIn(0.65f, 0.95f)
                WeatherEffectType.SNOW -> (0.55f + weather.snowIntensity * 0.35f).coerceIn(0.60f, 0.90f)
                WeatherEffectType.CLOUDY -> if (weather.cloudCoverage >= 0.60f) {
                    ((weather.cloudCoverage - 0.60f) / 0.40f * 0.55f + 0.35f).coerceIn(0.35f, 0.90f)
                } else {
                    0f
                }
                else -> 0f
            }
        }

        internal data class CloudPalette(
            val hiR: Float, val hiG: Float, val hiB: Float,
            val midR: Float, val midG: Float, val midB: Float,
            val shR: Float, val shG: Float, val shB: Float
        )

        internal fun cloudPaletteForPhase(phase: DayPhase): CloudPalette = when (phase) {
            DayPhase.DAWN -> CloudPalette(1.000f, 0.831f, 0.722f, 0.780f, 0.576f, 0.588f, 0.369f, 0.329f, 0.459f)
            DayPhase.SUNRISE -> CloudPalette(1.000f, 0.886f, 0.722f, 0.902f, 0.702f, 0.604f, 0.478f, 0.416f, 0.525f)
            DayPhase.GOLDEN_HOUR -> CloudPalette(0.950f, 0.540f, 0.400f, 0.560f, 0.470f, 0.590f, 0.230f, 0.280f, 0.420f)
            DayPhase.SUNSET -> CloudPalette(1.000f, 0.788f, 0.600f, 0.859f, 0.549f, 0.478f, 0.412f, 0.325f, 0.451f)
            DayPhase.TWILIGHT -> CloudPalette(0.651f, 0.525f, 0.510f, 0.471f, 0.400f, 0.459f, 0.263f, 0.255f, 0.341f)
            DayPhase.NIGHT -> CloudPalette(0.560f, 0.640f, 0.780f, 0.340f, 0.410f, 0.540f, 0.130f, 0.170f, 0.270f)
            else -> CloudPalette(0.976f, 0.984f, 0.996f, 0.851f, 0.890f, 0.941f, 0.580f, 0.678f, 0.788f)
        }

        internal fun windDirectionToHorizontalComponent(windDirectionDeg: Int?): Float {
            if (windDirectionDeg == null || windDirectionDeg < 0 || windDirectionDeg > 360) return 1f
            return (-kotlin.math.sin(Math.toRadians(windDirectionDeg.toDouble()))).toFloat()
        }
        const val DIAGNOSTIC_RENDER_TEST = false
        const val CONSTANT_CLOUD_TEST = false
        const val CLOUD_NOISE_DEBUG = false
        const val CLOUD_ALPHA_DEBUG = false
        // 0=Normal, 1=Mode A (Solid Red), 2=Mode B (50% White), 3=Mode C (UV RG), 4=Mode D (Raw FBM), 5=Mode E (Norm FBM)
        const val CLOUD_DIAG_MODE = 0
        const val FORCED_CLOUD_COVERAGE_TEST = 0.35f
        private const val SKY_VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute float aFactor;
            varying float vFactor;
            void main() {
                vFactor = aFactor;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val SKY_FRAGMENT_SHADER = """
            precision mediump float;
            varying float vFactor;
            uniform vec3 uTopColor;
            uniform vec3 uMidColor;
            uniform vec3 uBottomColor;
            void main() {
                float f = clamp(vFactor, 0.0, 1.0);
                vec3 lower = mix(uBottomColor, uMidColor, smoothstep(0.0, 0.52, f));
                vec3 col = mix(lower, uTopColor, smoothstep(0.42, 1.0, f));
                gl_FragColor = vec4(col, 1.0);
            }
        """

        private const val BG_TEX_VERTEX_SHADER = """
            attribute vec2 aPosition;
            uniform vec2 uUvScale;
            varying vec2 vUv;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vec2 uv = vec2(aPosition.x * 0.5 + 0.5, 0.5 - aPosition.y * 0.5);
                vUv = (uv - 0.5) * uUvScale + 0.5;
            }
        """

        private const val BG_TEX_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uTint;
            uniform float uAlpha;
            varying vec2 vUv;
            void main() {
                vec4 c = texture2D(uTex, vUv);
                gl_FragColor = vec4(c.rgb * uTint, uAlpha);
            }
        """

        private const val FOG_VERTEX_SHADER = """
            attribute vec2 aPosition;
            varying vec2 vUv;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vUv = aPosition * 0.5 + 0.5;
            }
        """

        private const val FOG_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vUv;
            uniform vec3 uFogColor;
            uniform float uDensity;
            uniform float uTime;
            uniform float uBandCenter;
            uniform float uBandSpread;
            uniform sampler2D uCloudWispyTex;
            void main() {
                float dy = (vUv.y - uBandCenter) / max(uBandSpread, 0.05);
                float vert = exp(-dy * dy * 1.8);
                float mistNoise = texture2D(uCloudWispyTex, vec2(vUv.x * 1.6 + uTime, vUv.y * 2.2)).r;
                float alpha = clamp(uDensity * vert * (0.55 + 0.45 * mistNoise), 0.0, 0.72);
                gl_FragColor = vec4(uFogColor, alpha);
            }
        """

        private const val RAIN_VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute float aProgress;
            varying float vProgress;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vProgress = aProgress;
            }
        """

        private const val RAIN_FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            varying float vProgress;
            void main() {
                float fade = smoothstep(0.0, 0.25, vProgress) * (1.0 - smoothstep(0.75, 1.0, vProgress) * 0.45);
                gl_FragColor = vec4(uColor.rgb, uColor.a * fade);
            }
        """

        private const val SNOW_VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute float aSize;
            attribute float aAlpha;
            attribute float aPhase;
            varying float vAlpha;
            varying float vPhase;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                gl_PointSize = aSize;
                vAlpha = aAlpha;
                vPhase = aPhase;
            }
        """

        private const val SNOW_FRAGMENT_SHADER = """
            precision mediump float;
            varying float vAlpha;
            varying float vPhase;
            void main() {
                vec2 p = gl_PointCoord - vec2(0.5, 0.5);
                float angle = atan(p.y, p.x) + vPhase;
                float irregular = 0.44 + 0.04 * cos(angle * 3.0) + 0.025 * sin(angle * 5.0);
                float dist = length(p);
                if (dist > irregular) discard;
                float edge = smoothstep(irregular, 0.08, dist);
                gl_FragColor = vec4(0.93, 0.96, 1.0, vAlpha * edge);
            }
        """

        private const val SOLID_VERTEX_SHADER = """
            attribute vec2 aPosition;
            void main() {
                gl_PointSize = 4.5;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val SOLID_FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            void main() {
                gl_FragColor = uColor;
            }
        """

        private const val DISC_VERTEX_SHADER = """
            attribute vec2 aPosition;
            varying vec2 vPos;
            void main() {
                vPos = aPosition;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val DISC_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vPos;
            uniform vec2 uCenter;
            uniform float uRadius;
            uniform float uAspect;
            uniform vec3 uColor;
            void main() {
                vec2 d = vPos - uCenter;
                d.x *= uAspect;
                float dist = length(d);
                float core = smoothstep(uRadius * 0.42, uRadius * 0.18, dist);
                float halo = exp(-dist / (uRadius * 0.45)) * 0.55;
                float alpha = clamp(core + halo * smoothstep(uRadius, uRadius * 0.2, dist), 0.0, 1.0);
                gl_FragColor = vec4(uColor, alpha);
            }
        """

        private const val CLOUD_VERTEX_SHADER = """
            attribute vec2 aPosition;
            varying vec2 vUv;
            void main() {
                vUv = aPosition * 0.5 + 0.5;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val CLOUD_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vUv;
            uniform float uTime;
            uniform float uCoverage;
            uniform float uOvercast;
            uniform float uAspect;
            uniform vec2 uVertRange;
            uniform float uScale;
            uniform float uStretchX;
            uniform float uDensity;
            uniform float uSoftness;
            uniform float uOpacity;
            uniform float uWarpAmp;
            uniform int uLayerType;
            uniform vec3 uHighlightColor;
            uniform vec3 uMidtoneColor;
            uniform vec3 uShadowColor;
            uniform vec2 uSunDir;
            uniform vec3 uSkyAmbient;
            uniform int uUseTextures;
            uniform int uUseLut;
            uniform int uUseSkyMask;
            uniform vec2 uMaskUvScale;
            uniform sampler2D uCloudBaseTex;
            uniform sampler2D uCloudWispyTex;
            uniform sampler2D uCloudLutTex;
            uniform sampler2D uSkyMaskTex;

            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(12.9898, 78.233))) * 437.5453);
            }

            float noise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
                return mix(
                    mix(hash(i + vec2(0.0, 0.0)), hash(i + vec2(1.0, 0.0)), u.x),
                    mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x),
                    u.y
                );
            }

            float fbm(vec2 p) {
                float v = 0.0;
                float a = 0.5;
                mat2 rot = mat2(0.80, 0.60, -0.60, 0.80);
                for (int i = 0; i < 4; i++) {
                    v += a * noise(p);
                    p = rot * p * 2.03;
                    a *= 0.5;
                }
                return v / 0.9375;
            }

            void main() {
                float vMin = mix(uVertRange.x, 0.20, uOvercast);
                float vMax = (uOvercast > 0.05) ? 1.15 : uVertRange.y;
                float bandIn = smoothstep(vMin, vMin + 0.14, vUv.y);
                float bandOut = 1.0 - smoothstep(vMax - 0.14, vMax, vUv.y);
                float bandMask = bandIn * bandOut;
                if (bandMask <= 0.001) discard;

                vec2 uv = vec2(vUv.x * uAspect * (uScale / max(uStretchX, 0.1)) - uTime, vUv.y * uScale);
                if (uUseTextures == 1) {
                    if (uLayerType == 0) {
                        float w1 = texture2D(uCloudWispyTex, uv).r;
                        float w2 = texture2D(uCloudWispyTex, uv * 2.17 + vec2(0.41, 0.19)).r;
                        float cirrus = smoothstep(0.50 - uCoverage * 0.12, 0.50 + uSoftness, mix(w1, w2, 0.4));
                        float alpha = cirrus * bandMask * uOpacity * clamp(uCoverage * 1.15, 0.0, 1.0);
                        if (uUseSkyMask == 1) {
                            vec2 maskUv = (vec2(vUv.x, 1.0 - vUv.y) - 0.5) * uMaskUvScale + 0.5;
                            alpha *= texture2D(uSkyMaskTex, maskUv).r;
                        }
                        gl_FragColor = vec4(mix(uMidtoneColor, uHighlightColor, 0.7), alpha);
                        return;
                    }
                    float wispyX = texture2D(uCloudWispyTex, uv * 1.45 + vec2(uTime * 0.35 + 0.23, 0.47)).r;
                    float wispyY = texture2D(uCloudWispyTex, uv * 1.45 + vec2(0.71, uTime * 0.22 + 0.19)).r;
                    vec2 warp = vec2(wispyX - 0.5, (wispyY - 0.5) * 0.65) * uWarpAmp;
                    float base1 = texture2D(uCloudBaseTex, uv + warp).r;
                    float base2 = texture2D(uCloudBaseTex, uv * 2.13 + vec2(0.37, 0.71)).r;
                    float baseTex = mix(base1, base2, 0.35);

                    float baseSun = texture2D(uCloudBaseTex, uv + warp + uSunDir * 0.045).r;

                    float bandPos = clamp((vUv.y - vMin) / max(vMax - vMin, 0.001), 0.0, 1.0);
                    float baseShape = smoothstep(0.0, 0.22, bandPos);
                    float topShape = 1.0 - smoothstep(0.62, 1.0, bandPos) * 0.45;
                    float cumulusProfile = mix(1.0, baseShape * topShape, 1.0 - uOvercast * 0.65);

                    float eroded = baseTex * cumulusProfile - (1.0 - wispyX) * 0.16;
                    float effDensity = mix(uDensity * uCoverage, 0.92, uOvercast);
                    float threshold = mix(0.68, 0.16, clamp(effDensity, 0.0, 1.0));
                    float cloud = smoothstep(threshold, threshold + uSoftness, eroded);
                    cloud = mix(cloud, max(cloud, 0.78 + 0.22 * eroded), uOvercast);

                    float sunGrad = clamp((baseTex - baseSun) * 2.4 + 0.5, 0.0, 1.0);
                    float vertLight = smoothstep(0.08, 0.88, bandPos);
                    float thickness = smoothstep(0.2, 0.85, baseTex);
                    float lightFactor = clamp(mix(vertLight, sunGrad, 0.55) * (1.0 - 0.25 * thickness) + 0.10, 0.0, 1.0);
                    lightFactor = mix(lightFactor, smoothstep(0.22, 0.78, eroded), uOvercast * 0.60);
                    vec3 col;
                    if (uUseLut == 1) {
                        col = texture2D(uCloudLutTex, vec2(clamp(lightFactor, 0.002, 0.998), 0.5)).rgb;
                    } else {
                        col = mix(uShadowColor, uMidtoneColor, smoothstep(0.0, 0.52, lightFactor));
                        col = mix(col, uHighlightColor, smoothstep(0.48, 0.96, lightFactor));
                    }
                    float rimBoost = pow(lightFactor, 2.2) * 0.18 * (1.0 - uOvercast * 0.7);
                    col = mix(col, uHighlightColor, clamp(rimBoost, 0.0, 0.25));
                    col = mix(col, uSkyAmbient, (1.0 - lightFactor) * 0.15);

                    float alpha = cloud * bandMask * mix(uOpacity, 0.95, uOvercast);
                    if (uUseSkyMask == 1) {
                        vec2 maskUv = (vec2(vUv.x, 1.0 - vUv.y) - 0.5) * uMaskUvScale + 0.5;
                        alpha *= texture2D(uSkyMaskTex, maskUv).r;
                    }
                    gl_FragColor = vec4(col, alpha);
                    return;
                }
                float baseN = clamp((fbm(uv) - 0.30) / 0.40, 0.0, 1.0);
                float detailN = clamp((fbm(uv * 2.13 + vec2(1.7, 3.1)) - 0.30) / 0.40, 0.0, 1.0);
                float eroded = baseN - (1.0 - detailN) * 0.20;
                float effDensity = mix(uDensity * uCoverage, 0.92, uOvercast);
                float threshold = mix(0.68, 0.16, clamp(effDensity, 0.0, 1.0));
                float cloud = smoothstep(threshold, threshold + uSoftness, eroded);
                vec3 col = mix(uShadowColor, uHighlightColor, clamp(baseN, 0.0, 1.0));
                float alpha = cloud * bandMask * mix(uOpacity, 0.95, uOvercast);
                gl_FragColor = vec4(col, alpha);
            }
        """

        private const val BLIT_VERTEX_SHADER = """
            attribute vec2 aPosition;
            varying vec2 vUv;
            void main() {
                vUv = aPosition * 0.5 + 0.5;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val BLIT_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uBgTex;
            void main() {
                gl_FragColor = texture2D(uBgTex, vUv);
            }
        """

        private const val DROPLET_VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aLocalUv;
            attribute float aRadius;
            varying vec2 vLocalUv;
            varying vec2 vScreenUv;
            varying float vRadius;
            void main() {
                vLocalUv = aLocalUv;
                vScreenUv = aPosition * 0.5 + 0.5;
                vRadius = aRadius;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val DROPLET_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vLocalUv;
            varying vec2 vScreenUv;
            varying float vRadius;
            uniform sampler2D uBgTex;
            uniform float uAspect;
            void main() {
                vec2 p = vLocalUv;
                p.x *= mix(0.92, 1.24, p.y * 0.5 + 0.5);
                float r2 = dot(p, p);
                if (r2 > 1.0) discard;

                float r = sqrt(r2);
                float edge = 1.0 - smoothstep(0.86, 1.0, r);
                vec3 n = vec3(p.x, p.y, sqrt(max(0.0, 1.0 - r2)));

                vec2 uvOffset = vec2(n.x / uAspect, n.y) * (0.5 * vRadius * 1.20);
                vec3 refracted = texture2D(uBgTex, clamp(vScreenUv - uvOffset, 0.001, 0.999)).rgb;

                float rimShade = mix(0.88, 1.03, smoothstep(-0.7, 0.5, n.y));
                float bottomCaustic = smoothstep(0.25, 0.9, -n.y) * smoothstep(0.45, 0.9, r) * 0.14;
                vec3 lightDir = normalize(vec3(-0.35, 0.75, 0.55));
                float spec = pow(max(dot(n, lightDir), 0.0), 40.0) * 0.14;

                vec3 finalCol = clamp(refracted * (rimShade + bottomCaustic) + vec3(spec), 0.0, 1.0);
                gl_FragColor = vec4(finalCol, edge);
            }
        """

        private const val TRAIL_VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vUv = aUv;
            }
        """

        private const val TRAIL_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vUv;
            void main() {
                float across = 1.0 - smoothstep(0.3, 1.0, abs(vUv.x));
                float along = 1.0 - smoothstep(0.0, 0.85, vUv.y);
                float alpha = across * along * 0.12;
                gl_FragColor = vec4(0.85, 0.92, 1.0, alpha);
            }
        """

        private const val MOUNTAIN_VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute float aNormHeight;
            attribute float aSlope;
            varying vec2 vPos;
            varying float vNormHeight;
            varying float vSlope;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vPos = aPosition;
                vNormHeight = aNormHeight;
                vSlope = aSlope;
            }
        """

        private const val MOUNTAIN_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vPos;
            varying float vNormHeight;
            varying float vSlope;
            uniform vec3 uBaseColor;
            uniform vec3 uSnowColor;
            uniform vec2 uSunDir;
            uniform float uSnowLine;
            uniform float uSnowBoost;

            float mHash(vec2 p) {
                vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            void main() {
                float sunLit = clamp(0.55 + 0.45 * (vSlope * uSunDir.x + 0.30 * uSunDir.y), 0.20, 1.0);
                float rock = mHash(floor(vPos * 90.0)) * 0.07 - 0.035;
                float depthShade = mix(0.68, 1.05, vNormHeight);
                float snowMask = smoothstep(uSnowLine - uSnowBoost, uSnowLine + 0.18 - uSnowBoost, vNormHeight + rock * 0.8) * (0.65 + 0.35 * sunLit);
                vec3 rockCol = uBaseColor * depthShade * sunLit + vec3(rock);
                vec3 snowCol = uSnowColor * (0.72 + 0.28 * sunLit);
                vec3 finalCol = mix(rockCol, snowCol, clamp(snowMask, 0.0, 0.88));
                gl_FragColor = vec4(finalCol, 1.0);
            }
        """

        private const val MOON_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vPos;
            uniform vec2 uCenter;
            uniform float uRadius;
            uniform float uAspect;
            uniform float uIllumination;
            uniform float uWaxing;
            uniform sampler2D uMoonTex;

            void main() {
                vec2 p = vec2((vPos.x - uCenter.x) * uAspect, vPos.y - uCenter.y) / max(uRadius, 0.0001);
                float r2 = dot(p, p);
                if (r2 > 1.0) discard;
                float r = sqrt(r2);
                float edge = 1.0 - smoothstep(0.92, 1.0, r);
                float z = sqrt(max(0.0, 1.0 - r2));
                float k = clamp(uIllumination, 0.0, 1.0);
                float cosPhase = 2.0 * k - 1.0;
                float sinPhase = sqrt(max(0.0, 1.0 - cosPhase * cosPhase)) * uWaxing;
                float sunDot = p.x * sinPhase + z * cosPhase;
                float lit = smoothstep(-0.08, 0.14, sunDot);

                vec2 texUv = vec2(p.x * 0.5 + 0.5, 0.5 - p.y * 0.5);
                vec3 texCol = texture2D(uMoonTex, texUv).rgb;
                vec3 darkCol = texCol * 0.12 + vec3(0.04, 0.05, 0.08);
                vec3 moonCol = mix(darkCol, texCol, lit);
                float alpha = edge * mix(0.45, 1.0, lit);
                gl_FragColor = vec4(moonCol, alpha);
            }
        """
    }
}
