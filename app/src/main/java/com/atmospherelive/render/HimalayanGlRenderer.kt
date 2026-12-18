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
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class HimalayanGlRenderer(private val context: Context) {

    private var skyProgram = 0
    private var solidProgram = 0
    private var discProgram = 0
    private var moonProgram = 0
    private var cloudProgram = 0
    private var blitProgram = 0
    private var dropletProgram = 0
    private var trailProgram = 0
    private var cloudBaseTexId = 0
    private var cloudWispyTexId = 0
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

    private val skyBuffer: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, 1f, 1f,
            -1f, -1f, 0f,
            1f, 1f, 1f,
            1f, -1f, 0f
        )
    )

    private val farMountainBuffer = buildMountainStrip(
        baseY = -1.0f,
        heights = floatArrayOf(0.08f, 0.24f, 0.14f, 0.34f, 0.20f, 0.30f, 0.10f, 0.22f, 0.05f)
    )
    private val midMountainBuffer = buildMountainStrip(
        baseY = -1.0f,
        heights = floatArrayOf(-0.08f, 0.06f, -0.02f, 0.14f, 0.02f, 0.10f, -0.06f, 0.04f, -0.10f)
    )
    private val nearMountainBuffer = buildMountainStrip(
        baseY = -1.0f,
        heights = floatArrayOf(-0.26f, -0.14f, -0.22f, -0.08f, -0.18f, -0.12f, -0.28f)
    )

    private val starCoords = FloatArray(80 * 2) { i ->
        if (i % 2 == 0) Random.nextFloat() * 1.9f - 0.95f else Random.nextFloat() * 0.85f + 0.05f
    }
    private val starBuffer = createFloatBuffer(starCoords)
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
    private val rainVertices = FloatArray(maxRainDrops * 12)
    private val rainBuffer = createFloatBuffer(rainVertices)

    private val maxSnowFlakes = 90
    private val snowX = FloatArray(maxSnowFlakes) { Random.nextFloat() * 2f - 1f }
    private val snowY = FloatArray(maxSnowFlakes) { Random.nextFloat() * 2f - 1f }
    private val snowSpeed = FloatArray(maxSnowFlakes) { 0.006f + Random.nextFloat() * 0.008f }
    private val snowPhase = FloatArray(maxSnowFlakes) { Random.nextFloat() * 6.28f }
    private val snowVertices = FloatArray(maxSnowFlakes * 2)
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
        discProgram = createProgram(DISC_VERTEX_SHADER, DISC_FRAGMENT_SHADER)
        moonProgram = createProgram(DISC_VERTEX_SHADER, MOON_FRAGMENT_SHADER)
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
    }

    private fun releaseCloudTextures() {
        val ids = intArrayOf(cloudBaseTexId, cloudWispyTexId).filter { it != 0 }.toIntArray()
        if (ids.isNotEmpty()) {
            GLES20.glDeleteTextures(ids.size, ids, 0)
        }
        cloudBaseTexId = 0
        cloudWispyTexId = 0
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

    fun drawFrame(
        state: DayNightState,
        weather: WeatherRenderState = WeatherRenderState(),
        elapsedSec: Float
    ) {
        if (!surfaceValid) return
        val dt = if (lastElapsedSec < 0f) {
            1f / 60f
        } else {
            (elapsedSec - lastElapsedSec).coerceIn(0f, 0.05f)
        }
        lastElapsedSec = elapsedSec

        val useGlassDroplets = weather.rainIntensity > 0.02f && ensureFbo()
        if (useGlassDroplets) {
            // Pass 1: Render landscape + secondary rain into FBO
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
            GLES20.glViewport(0, 0, fboWidth, fboHeight)
            drawScene(state, weather, elapsedSec, dt)

            // Pass 2: Composite FBO texture onto screen
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
            drawFboBlit()

            // Pass 3: Foreground glass droplets with localized refraction
            drawGlassDroplets(weather.rainIntensity, dt)
        } else {
            drawScene(state, weather, elapsedSec, dt)
        }
    }

    private fun drawScene(
        state: DayNightState,
        weather: WeatherRenderState,
        elapsedSec: Float,
        dt: Float
    ) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        drawSky(state.skyTop, state.skyMid, state.skyBottom)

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

        if (shouldShowMoon(state, weather)) {
            drawMoonDisc(state.moonX, state.moonY, 0.10f, state.moonIllumination, state.moonIsWaxing)
        }

        if (weather.cloudCoverage > 0.05f) {
            drawClouds(state, weather, elapsedSec)
        }

        drawMountainLayer(farMountainBuffer, 18, state.farMountain)
        drawMountainLayer(midMountainBuffer, 18, state.midMountain)
        drawMountainLayer(nearMountainBuffer, 14, state.nearMountain)

        if (weather.fogDensity > 0.02f) {
            drawFogOverlay(state, weather.fogDensity)
        }

        if (weather.rainIntensity > 0.02f) {
            drawRain(weather.rainIntensity, weather.windVelocity, dt)
        }

        if (weather.snowIntensity > 0.02f) {
            drawSnow(weather.snowIntensity, weather.windVelocity, elapsedSec)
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

    private fun drawClouds(state: DayNightState, weather: WeatherRenderState, elapsedSec: Float) {
        val posHandle = GLES20.glGetAttribLocation(cloudProgram, "aPosition")
        val timeHandle = GLES20.glGetUniformLocation(cloudProgram, "uTime")
        val coverageHandle = GLES20.glGetUniformLocation(cloudProgram, "uCoverage")
        val overcastHandle = GLES20.glGetUniformLocation(cloudProgram, "uOvercast")
        val aspectHandle = GLES20.glGetUniformLocation(cloudProgram, "uAspect")
        val colorHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudColor")
        val horizonColorHandle = GLES20.glGetUniformLocation(cloudProgram, "uHorizonGlowColor")
        val useTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uUseTextures")
        val baseTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudBaseTex")
        val wispyTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudWispyTex")

        val effectiveCoverage = weather.cloudCoverage.coerceIn(0f, 1f)
        val overcast = precipitationOvercastFactor(weather)
        val effectiveTime = elapsedSec * weather.windVelocity * 0.12f

        val isNight = state.starAlpha > 0.4f
        val baseR = if (isNight) 0.30f else 0.96f
        val baseG = if (isNight) 0.35f else 0.97f
        val baseB = if (isNight) 0.48f else 1.0f
        val rainR = if (isNight) 0.14f else 0.46f
        val rainG = if (isNight) 0.17f else 0.51f
        val rainB = if (isNight) 0.24f else 0.58f
        val r = baseR + (rainR - baseR) * overcast
        val g = baseG + (rainG - baseG) * overcast
        val b = baseB + (rainB - baseB) * overcast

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

        discBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)

        GLES20.glUniform1f(timeHandle, effectiveTime)
        GLES20.glUniform1f(coverageHandle, effectiveCoverage)
        GLES20.glUniform1f(overcastHandle, overcast)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform3f(colorHandle, r, g, b)
        GLES20.glUniform3f(horizonColorHandle, state.skyBottom.r, state.skyBottom.g, state.skyBottom.b)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawMoonDisc(cx: Float, cy: Float, radius: Float, illumination: Float, isWaxing: Boolean) {
        val rx = radius / aspectRatio.coerceAtLeast(0.25f)
        val ry = radius
        discVertices[0] = cx - rx; discVertices[1] = cy + ry
        discVertices[2] = cx - rx; discVertices[3] = cy - ry
        discVertices[4] = cx + rx; discVertices[5] = cy + ry
        discVertices[6] = cx + rx; discVertices[7] = cy - ry
        discBuffer.clear()
        discBuffer.put(discVertices)
        discBuffer.position(0)

        GLES20.glUseProgram(moonProgram)
        val posHandle = GLES20.glGetAttribLocation(moonProgram, "aPosition")
        val centerHandle = GLES20.glGetUniformLocation(moonProgram, "uCenter")
        val radiusHandle = GLES20.glGetUniformLocation(moonProgram, "uRadius")
        val aspectHandle = GLES20.glGetUniformLocation(moonProgram, "uAspect")
        val illumHandle = GLES20.glGetUniformLocation(moonProgram, "uIllumination")
        val waxingHandle = GLES20.glGetUniformLocation(moonProgram, "uWaxing")

        discBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)
        GLES20.glUniform2f(centerHandle, cx, cy)
        GLES20.glUniform1f(radiusHandle, radius)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform1f(illumHandle, illumination.coerceIn(0f, 1f))
        GLES20.glUniform1f(waxingHandle, if (isWaxing) 1.0f else -1.0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawFogOverlay(state: DayNightState, density: Float) {
        GLES20.glUseProgram(solidProgram)
        val posHandle = GLES20.glGetAttribLocation(solidProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(solidProgram, "uColor")
        val isNight = state.starAlpha > 0.4f
        val r = if (isNight) 0.15f else 0.80f
        val g = if (isNight) 0.18f else 0.84f
        val b = if (isNight) 0.26f else 0.90f

        discBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)
        GLES20.glUniform4f(colorHandle, r, g, b, density.coerceIn(0f, 0.70f))
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawMoonDisc(cx: Float, cy: Float, radius: Float, illumination: Float, isWaxing: Boolean) {
        val rx = radius / aspectRatio.coerceAtLeast(0.25f)
        val ry = radius
        discVertices[0] = cx - rx; discVertices[1] = cy + ry
        discVertices[2] = cx - rx; discVertices[3] = cy - ry
        discVertices[4] = cx + rx; discVertices[5] = cy + ry
        discVertices[6] = cx + rx; discVertices[7] = cy - ry
        discBuffer.clear()
        discBuffer.put(discVertices)
        discBuffer.position(0)

        GLES20.glUseProgram(moonProgram)
        val posHandle = GLES20.glGetAttribLocation(moonProgram, "aPosition")
        val centerHandle = GLES20.glGetUniformLocation(moonProgram, "uCenter")
        val radiusHandle = GLES20.glGetUniformLocation(moonProgram, "uRadius")
        val aspectHandle = GLES20.glGetUniformLocation(moonProgram, "uAspect")
        val illumHandle = GLES20.glGetUniformLocation(moonProgram, "uIllumination")
        val waxingHandle = GLES20.glGetUniformLocation(moonProgram, "uWaxing")

        discBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)
        GLES20.glUniform2f(centerHandle, cx, cy)
        GLES20.glUniform1f(radiusHandle, radius)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform1f(illumHandle, illumination.coerceIn(0f, 1f))
        GLES20.glUniform1f(waxingHandle, if (isWaxing) 1.0f else -1.0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawRain(intensity: Float, windVelocity: Float, dt: Float) {
        val activeTotal = (maxRainDrops * intensity).toInt().coerceIn(12, maxRainDrops)
        val farCount = activeTotal / 2
        val nearCount = activeTotal - farCount

        drawRainLayer(0, farCount, halfWidth = 0.0030f, alpha = 0.34f, windVelocity = windVelocity * 0.7f, dt = dt)
        drawRainLayer(maxRainDrops / 2, nearCount, halfWidth = 0.0056f, alpha = 0.56f, windVelocity = windVelocity * 1.15f, dt = dt)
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
            val vIdx = k * 12
            // Triangle 1 (tapered top -> wider bottom)
            rainVertices[vIdx] = x0 - topHalfW
            rainVertices[vIdx + 1] = y0
            rainVertices[vIdx + 2] = x1 - botHalfW
            rainVertices[vIdx + 3] = y1
            rainVertices[vIdx + 4] = x0 + topHalfW
            rainVertices[vIdx + 5] = y0
            // Triangle 2
            rainVertices[vIdx + 6] = x0 + topHalfW
            rainVertices[vIdx + 7] = y0
            rainVertices[vIdx + 8] = x1 - botHalfW
            rainVertices[vIdx + 9] = y1
            rainVertices[vIdx + 10] = x1 + botHalfW
            rainVertices[vIdx + 11] = y1
        }
        rainBuffer.clear()
        rainBuffer.put(rainVertices, 0, count * 12)
        rainBuffer.position(0)

        GLES20.glUseProgram(solidProgram)
        val posHandle = GLES20.glGetAttribLocation(solidProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(solidProgram, "uColor")
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, rainBuffer)
        GLES20.glUniform4f(colorHandle, 0.78f, 0.88f, 1.0f, alpha)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count * 6)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawSnow(intensity: Float, windVelocity: Float, elapsedSec: Float) {
        val activeCount = (maxSnowFlakes * intensity).toInt().coerceIn(10, maxSnowFlakes)
        for (i in 0 until activeCount) {
            snowY[i] -= snowSpeed[i]
            snowX[i] += windVelocity * 0.008f + sin(elapsedSec * 1.8f + snowPhase[i]) * 0.002f
            if (snowY[i] < -1.05f) {
                snowY[i] = 1.05f
                snowX[i] = Random.nextFloat() * 2f - 1f
            }
            val idx = i * 2
            snowVertices[idx] = snowX[i]
            snowVertices[idx + 1] = snowY[i]
        }
        snowBuffer.clear()
        snowBuffer.put(snowVertices, 0, activeCount * 2)
        snowBuffer.position(0)

        GLES20.glUseProgram(solidProgram)
        val posHandle = GLES20.glGetAttribLocation(solidProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(solidProgram, "uColor")
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, snowBuffer)
        GLES20.glUniform4f(colorHandle, 1f, 1f, 1f, 0.85f)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, activeCount)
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
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)

        GLES20.glUniform2f(centerHandle, cx, cy)
        GLES20.glUniform1f(radiusHandle, radius)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform3f(colorHandle, color.r, color.g, color.b)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawMoonDisc(cx: Float, cy: Float, radius: Float, illumination: Float, isWaxing: Boolean) {
        val rx = radius / aspectRatio.coerceAtLeast(0.25f)
        val ry = radius
        discVertices[0] = cx - rx; discVertices[1] = cy + ry
        discVertices[2] = cx - rx; discVertices[3] = cy - ry
        discVertices[4] = cx + rx; discVertices[5] = cy + ry
        discVertices[6] = cx + rx; discVertices[7] = cy - ry
        discBuffer.clear()
        discBuffer.put(discVertices)
        discBuffer.position(0)

        GLES20.glUseProgram(moonProgram)
        val posHandle = GLES20.glGetAttribLocation(moonProgram, "aPosition")
        val centerHandle = GLES20.glGetUniformLocation(moonProgram, "uCenter")
        val radiusHandle = GLES20.glGetUniformLocation(moonProgram, "uRadius")
        val aspectHandle = GLES20.glGetUniformLocation(moonProgram, "uAspect")
        val illumHandle = GLES20.glGetUniformLocation(moonProgram, "uIllumination")
        val waxingHandle = GLES20.glGetUniformLocation(moonProgram, "uWaxing")

        discBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)
        GLES20.glUniform2f(centerHandle, cx, cy)
        GLES20.glUniform1f(radiusHandle, radius)
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform1f(illumHandle, illumination.coerceIn(0f, 1f))
        GLES20.glUniform1f(waxingHandle, if (isWaxing) 1.0f else -1.0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawMountainLayer(buffer: FloatBuffer, vertexCount: Int, color: RgbColor) {
        GLES20.glUseProgram(solidProgram)
        val posHandle = GLES20.glGetAttribLocation(solidProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(solidProgram, "uColor")

        buffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, buffer)
        GLES20.glUniform4f(colorHandle, color.r, color.g, color.b, 1f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun buildMountainStrip(baseY: Float, heights: FloatArray): FloatBuffer {
        val floats = FloatArray(heights.size * 4)
        val stepX = 2.0f / (heights.size - 1)
        for (i in heights.indices) {
            val x = -1.0f + i * stepX
            val idx = i * 4
            floats[idx] = x
            floats[idx + 1] = heights[i]
            floats[idx + 2] = x
            floats[idx + 3] = baseY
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
            Log.e("HimalayanGlRenderer", "Program link error: ${GLES20.glGetProgramInfoLog(program)}")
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

    companion object {
        internal fun shouldShowSun(state: DayNightState, weather: WeatherRenderState): Boolean {
            return state.sunVisible && weather.rainIntensity <= 0.02f && weather.cloudCoverage < 0.85f
        }

        internal fun shouldShowMoon(state: DayNightState, weather: WeatherRenderState): Boolean {
            return state.moonVisible && weather.rainIntensity <= 0.02f && weather.cloudCoverage < 0.85f
        }

        internal fun precipitationOvercastFactor(weather: WeatherRenderState): Float {
            return when (weather.effectType) {
                WeatherEffectType.THUNDERSTORM -> 1.0f
                WeatherEffectType.RAIN -> (0.55f + weather.rainIntensity * 0.40f).coerceIn(0.65f, 0.95f)
                else -> 0f
            }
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
            uniform vec3 uCloudColor;
            uniform vec3 uHorizonGlowColor;
            uniform int uUseTextures;
            uniform sampler2D uCloudBaseTex;
            uniform sampler2D uCloudWispyTex;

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
                float skyMask = mix(smoothstep(0.32, 0.72, vUv.y), smoothstep(0.20, 0.52, vUv.y), uOvercast);
                float maxAlpha = mix(0.62, 0.94, uOvercast);
                if (uUseTextures == 1) {
                    vec2 uv1 = vec2(vUv.x * uAspect * 3.8 + uTime, vUv.y * 4.4);
                    vec2 uv2 = vec2(vUv.x * uAspect * 5.2 + uTime * 1.4, vUv.y * 7.2 + 0.42);
                    float baseTex = texture2D(uCloudBaseTex, uv1).r;
                    float wispyTex = texture2D(uCloudWispyTex, uv2).r;
                    float broadTex = texture2D(uCloudBaseTex, uv1 * 0.45 + vec2(0.31, 0.17)).r;

                    float eroded = baseTex - (1.0 - wispyTex) * 0.14;
                    float clearThreshold = mix(0.64, 0.24, uCoverage);
                    float clearCloud = smoothstep(clearThreshold, clearThreshold + 0.16, eroded);

                    float precipThreshold = mix(0.26, 0.18, uOvercast);
                    float precipDetail = smoothstep(precipThreshold, precipThreshold + 0.30, eroded);
                    float broadDeck = smoothstep(0.28, 0.58, broadTex * 0.7 + wispyTex * 0.3);
                    float precipCloud = max(broadDeck * 0.88, precipDetail);

                    float baseAlpha = mix(clearCloud * 0.52, precipCloud * 0.94, uOvercast) * skyMask;

                    float cirrusMask = smoothstep(0.45, 0.82, vUv.y);
                    float cirrus = smoothstep(0.54, 0.74, wispyTex);
                    float cirrusAlpha = cirrus * cirrusMask * 0.24 * uCoverage;

                    float clearShade = clamp(0.76 + 0.24 * (baseTex - (1.0 - wispyTex) * 0.16), 0.76, 1.0);
                    float precipShade = clamp(0.56 + 0.44 * (baseTex - (1.0 - wispyTex) * 0.20), 0.56, 1.0);
                    float shade = mix(clearShade, precipShade, uOvercast);
                    float horizonMix = (1.0 - smoothstep(0.30, 0.78, vUv.y)) * 0.45 * (1.0 - uOvercast * 0.80);
                    vec3 litColor = mix(uCloudColor, uHorizonGlowColor, horizonMix) * shade;
                    float alpha = clamp(baseAlpha + cirrusAlpha * (1.0 - baseAlpha), 0.0, maxAlpha);
                    gl_FragColor = vec4(litColor, alpha);
                    return;
                }
                vec2 uv = vec2(vUv.x * uAspect * 3.8 + uTime, vUv.y * 5.2);
                float baseN = clamp((fbm(uv) - 0.30) / 0.40, 0.0, 1.0);
                float detailN = clamp((fbm(uv * 2.4 + vec2(1.7, 3.1)) - 0.30) / 0.40, 0.0, 1.0);
                float threshold = mix(mix(0.66, 0.24, uCoverage), 0.18, uOvercast);
                float eroded = baseN - (1.0 - detailN) * 0.22;
                float cloud = smoothstep(threshold, threshold + mix(0.18, 0.30, uOvercast), eroded);
                float clearShade = clamp(0.80 + 0.20 * (baseN - (1.0 - detailN) * 0.25), 0.80, 1.0);
                float precipShade = clamp(0.58 + 0.42 * (baseN - (1.0 - detailN) * 0.25), 0.58, 1.0);
                float shade = mix(clearShade, precipShade, uOvercast);
                float alpha = clamp(cloud * skyMask * mix(0.56, 0.94, uOvercast), 0.0, maxAlpha);
                gl_FragColor = vec4(uCloudColor * shade, alpha);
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

        private const val MOON_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vScreenPos;
            uniform vec2 uCenter;
            uniform float uRadius;
            uniform float uAspect;
            uniform float uIllumination;
            uniform float uWaxing;
            void main() {
                vec2 p = vec2((vScreenPos.x - uCenter.x) * uAspect, vScreenPos.y - uCenter.y) / max(uRadius, 0.0001);
                float r2 = dot(p, p);
                if (r2 > 1.0) discard;
                float r = sqrt(r2);
                float edge = 1.0 - smoothstep(0.88, 1.0, r);
                float z = sqrt(max(0.0, 1.0 - r2));
                float k = clamp(uIllumination, 0.0, 1.0);
                float cosPhase = 1.0 - 2.0 * k;
                float sinPhase = sqrt(max(0.0, 1.0 - cosPhase * cosPhase)) * uWaxing;
                float sunDot = p.x * sinPhase + z * cosPhase;
                float lit = smoothstep(-0.08, 0.12, sunDot);
                vec3 moonCol = mix(vec3(0.10, 0.12, 0.18), vec3(0.90, 0.93, 1.0), lit);
                float alpha = edge * mix(0.35, 1.0, lit);
                gl_FragColor = vec4(moonCol, alpha);
            }
        """
    }
}
