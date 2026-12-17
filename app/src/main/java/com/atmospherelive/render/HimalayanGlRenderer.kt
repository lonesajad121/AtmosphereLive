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
import kotlin.math.sin
import kotlin.random.Random

class HimalayanGlRenderer(private val context: Context) {

    private var skyProgram = 0
    private var solidProgram = 0
    private var discProgram = 0
    private var cloudProgram = 0
    private var cloudBaseTexId = 0
    private var cloudWispyTexId = 0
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

    fun onSurfaceCreated() {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        skyProgram = createProgram(SKY_VERTEX_SHADER, SKY_FRAGMENT_SHADER)
        solidProgram = createProgram(SOLID_VERTEX_SHADER, SOLID_FRAGMENT_SHADER)
        discProgram = createProgram(DISC_VERTEX_SHADER, DISC_FRAGMENT_SHADER)
        cloudProgram = createProgram(CLOUD_VERTEX_SHADER, CLOUD_FRAGMENT_SHADER)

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
        GLES20.glViewport(0, 0, width, height)
        viewportWidth = width
        viewportHeight = height
        if (height > 0) {
            aspectRatio = width.toFloat() / height.toFloat()
        }
        Log.d("HimalayanGlRenderer", "onSurfaceChanged: ${width}x${height}, aspect=$aspectRatio")
    }

    fun drawFrame(
        state: DayNightState,
        weather: WeatherRenderState = WeatherRenderState(),
        elapsedSec: Float
    ) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        drawSky(state.skyTop, state.skyMid, state.skyBottom)

        if (state.starAlpha > 0.02f && weather.cloudCoverage < 0.75f && weather.fogDensity < 0.4f) {
            val twinkle = 0.85f + 0.15f * sin(elapsedSec * 2.0f)
            drawStars(state.starAlpha * twinkle * (1f - weather.cloudCoverage * 0.8f))
        }

        if (state.sunVisible) {
            val sunAlpha = (1f - weather.sunDimFactor).coerceIn(0.2f, 1f)
            drawCelestialDisc(state.sunX, state.sunY, 0.24f, RgbColor(1.0f * sunAlpha, 0.86f * sunAlpha, 0.58f * sunAlpha))
            drawCelestialDisc(state.sunX, state.sunY, 0.12f, RgbColor(1.0f * sunAlpha, 0.95f * sunAlpha, 0.78f * sunAlpha))
        }

        if (state.moonVisible && weather.cloudCoverage < 0.85f) {
            drawCelestialDisc(state.moonX, state.moonY, 0.10f, RgbColor(0.88f, 0.92f, 1.0f))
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

        val dt = if (lastElapsedSec < 0f) {
            1f / 60f
        } else {
            (elapsedSec - lastElapsedSec).coerceIn(0f, 0.05f)
        }
        lastElapsedSec = elapsedSec

        if (weather.rainIntensity > 0.02f) {
            drawRain(weather.rainIntensity, weather.windVelocity, dt)
        }

        if (weather.snowIntensity > 0.02f) {
            drawSnow(weather.snowIntensity, weather.windVelocity, elapsedSec)
        }
    }

    private fun drawClouds(state: DayNightState, weather: WeatherRenderState, elapsedSec: Float) {
        val posHandle = GLES20.glGetAttribLocation(cloudProgram, "aPosition")
        val timeHandle = GLES20.glGetUniformLocation(cloudProgram, "uTime")
        val coverageHandle = GLES20.glGetUniformLocation(cloudProgram, "uCoverage")
        val aspectHandle = GLES20.glGetUniformLocation(cloudProgram, "uAspect")
        val colorHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudColor")
        val horizonColorHandle = GLES20.glGetUniformLocation(cloudProgram, "uHorizonGlowColor")
        val useTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uUseTextures")
        val baseTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudBaseTex")
        val wispyTexHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudWispyTex")

        val effectiveCoverage = weather.cloudCoverage.coerceIn(0f, 1f)
        val effectiveTime = elapsedSec * weather.windVelocity * 0.12f

        val isNight = state.starAlpha > 0.4f
        val r = if (isNight) 0.30f else 0.96f
        val g = if (isNight) 0.35f else 0.97f
        val b = if (isNight) 0.48f else 1.0f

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
        GLES20.glUniform1f(aspectHandle, aspectRatio)
        GLES20.glUniform3f(colorHandle, r, g, b)
        GLES20.glUniform3f(horizonColorHandle, state.skyBottom.r, state.skyBottom.g, state.skyBottom.b)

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

    private fun drawRain(intensity: Float, windVelocity: Float, dt: Float) {
        val activeTotal = (maxRainDrops * intensity).toInt().coerceIn(12, maxRainDrops)
        val farCount = activeTotal / 2
        val nearCount = activeTotal - farCount

        drawRainLayer(0, farCount, halfWidth = 0.0022f, alpha = 0.28f, windVelocity = windVelocity * 0.7f, dt = dt)
        drawRainLayer(maxRainDrops / 2, nearCount, halfWidth = 0.0042f, alpha = 0.48f, windVelocity = windVelocity * 1.15f, dt = dt)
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
        val baseWindDx = windVelocity * 0.065f + 0.012f
        val frameScale = dt * 60f
        for (k in 0 until count) {
            val i = startIdx + k
            val dropDx = baseWindDx * rainSlantJitter[i]
            val safeLen = rainLength[i].coerceAtLeast(0.001f)
            val dyMove = rainSpeed[i] * frameScale
            val dxMove = dyMove * (dropDx / safeLen)
            rainY[i] -= dyMove
            rainX[i] += dxMove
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
                float skyMask = smoothstep(0.32, 0.72, vUv.y);
                if (uUseTextures == 1) {
                    vec2 uv1 = vec2(vUv.x * uAspect * 3.8 + uTime, vUv.y * 4.4);
                    vec2 uv2 = vec2(vUv.x * uAspect * 5.2 + uTime * 1.4, vUv.y * 7.2 + 0.42);
                    float baseTex = texture2D(uCloudBaseTex, uv1).r;
                    float wispyTex = texture2D(uCloudWispyTex, uv2).r;

                    float eroded = baseTex - (1.0 - wispyTex) * 0.14;
                    float threshold = mix(0.64, 0.24, uCoverage);
                    float cloud = smoothstep(threshold, threshold + 0.16, eroded);
                    float baseAlpha = cloud * skyMask * 0.52;

                    float cirrusMask = smoothstep(0.45, 0.82, vUv.y);
                    float cirrus = smoothstep(0.54, 0.74, wispyTex);
                    float cirrusAlpha = cirrus * cirrusMask * 0.24 * uCoverage;

                    float shade = clamp(0.76 + 0.24 * (baseTex - (1.0 - wispyTex) * 0.16), 0.76, 1.0);
                    float horizonMix = (1.0 - smoothstep(0.30, 0.78, vUv.y)) * 0.45;
                    vec3 litColor = mix(uCloudColor, uHorizonGlowColor, horizonMix) * shade;
                    float alpha = clamp(baseAlpha + cirrusAlpha * (1.0 - baseAlpha), 0.0, 0.62);
                    gl_FragColor = vec4(litColor, alpha);
                    return;
                }
                vec2 uv = vec2(vUv.x * uAspect * 3.8 + uTime, vUv.y * 5.2);
                float baseN = clamp((fbm(uv) - 0.30) / 0.40, 0.0, 1.0);
                float detailN = clamp((fbm(uv * 2.4 + vec2(1.7, 3.1)) - 0.30) / 0.40, 0.0, 1.0);
                float threshold = mix(0.66, 0.24, uCoverage);
                float eroded = baseN - (1.0 - detailN) * 0.22;
                float cloud = smoothstep(threshold, threshold + 0.18, eroded);
                float shade = clamp(0.80 + 0.20 * (baseN - (1.0 - detailN) * 0.25), 0.80, 1.0);
                float alpha = clamp(cloud * skyMask * 0.56, 0.0, 0.62);
                gl_FragColor = vec4(uCloudColor * shade, alpha);
            }
        """
    }
}
