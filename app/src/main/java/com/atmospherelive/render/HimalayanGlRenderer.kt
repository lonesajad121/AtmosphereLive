package com.atmospherelive.render

import android.opengl.GLES20
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sin
import kotlin.random.Random

class HimalayanGlRenderer {

    private var skyProgram = 0
    private var solidProgram = 0
    private var discProgram = 0
    private var cloudProgram = 0
    private var aspectRatio = 0.5625f
    private var viewportWidth = 0
    private var viewportHeight = 0
    private var frameCounter = 0

    private val diagRectBuffer = createFloatBuffer(FloatArray(8))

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
    private val rainSpeed = FloatArray(maxRainDrops) { 0.045f + Random.nextFloat() * 0.035f }
    private val rainVertices = FloatArray(maxRainDrops * 4)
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

        drawSky(state.skyTop, state.skyBottom)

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

        if (weather.cloudCoverage > 0.05f || DIAGNOSTIC_RENDER_TEST || FORCED_CLOUD_COVERAGE_TEST >= 0f) {
            drawClouds(state, weather, elapsedSec)
        }

        if (DIAGNOSTIC_RENDER_TEST) {
            drawDiagnosticRect(-0.5f, 0.65f, 0.35f, 0.14f, 1f, 0f, 1f) // Magenta via solidProgram
        }

        drawMountainLayer(farMountainBuffer, 18, state.farMountain)
        drawMountainLayer(midMountainBuffer, 18, state.midMountain)
        drawMountainLayer(nearMountainBuffer, 14, state.nearMountain)

        if (weather.fogDensity > 0.02f) {
            drawFogOverlay(state, weather.fogDensity)
        }

        if (weather.rainIntensity > 0.02f) {
            drawRain(weather.rainIntensity, weather.windVelocity)
        }

        if (weather.snowIntensity > 0.02f) {
            drawSnow(weather.snowIntensity, weather.windVelocity, elapsedSec)
        }
    }

    private fun drawClouds(state: DayNightState, weather: WeatherRenderState, elapsedSec: Float) {
        frameCounter++
        if (DIAGNOSTIC_RENDER_TEST) {
            drawDiagnosticRect(0.5f, 0.65f, 0.30f, 0.12f, 0f, 1f, 0f) // Green via solidProgram inside drawClouds()
            drawCloudProgramDiagnosticRect(0.0f, 0.35f, 0.35f, 0.12f) // Cyan via cloudProgram itself
        }
        val posHandle = GLES20.glGetAttribLocation(cloudProgram, "aPosition")
        val timeHandle = GLES20.glGetUniformLocation(cloudProgram, "uTime")
        val coverageHandle = GLES20.glGetUniformLocation(cloudProgram, "uCoverage")
        val colorHandle = GLES20.glGetUniformLocation(cloudProgram, "uCloudColor")
        val diagHandle = GLES20.glGetUniformLocation(cloudProgram, "uDiagnosticMode")
        val effectiveCoverage = if (FORCED_CLOUD_COVERAGE_TEST >= 0f) {
            FORCED_CLOUD_COVERAGE_TEST
        } else {
            weather.cloudCoverage.coerceIn(0f, 1f)
        }
        val effectiveTime = elapsedSec * weather.windVelocity * 0.25f
        if (frameCounter % 120 == 1) {
            Log.d(
                "HimalayanGlRenderer",
                "drawClouds: viewport=${viewportWidth}x${viewportHeight}, program=$cloudProgram, " +
                    "locs=($posHandle,$timeHandle,$coverageHandle,$colorHandle), " +
                    "uCoverage=$effectiveCoverage, uTime=$effectiveTime, uWind=${weather.windVelocity}"
            )
        }
        val isNight = state.starAlpha > 0.4f
        val r = if (isNight) 0.22f else 0.96f
        val g = if (isNight) 0.26f else 0.97f
        val b = if (isNight) 0.38f else 1.0f

        GLES20.glUseProgram(cloudProgram)

        discBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)

        val diagMode = when {
            CLOUD_DIAG_MODE in 1..5 -> CLOUD_DIAG_MODE
            CONSTANT_CLOUD_TEST -> 2
            CLOUD_NOISE_DEBUG -> 5
            CLOUD_ALPHA_DEBUG -> 6
            else -> 0
        }
        GLES20.glUniform1f(timeHandle, effectiveTime)
        GLES20.glUniform1f(coverageHandle, effectiveCoverage)
        GLES20.glUniform3f(colorHandle, r, g, b)
        GLES20.glUniform1i(diagHandle, diagMode)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
        if (frameCounter % 120 == 1) {
            val err = GLES20.glGetError()
            if (err != GLES20.GL_NO_ERROR) {
                Log.e("HimalayanGlRenderer", "glError after drawClouds: $err")
            }
        }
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
        if (frameCounter % 120 == 1) {
            val err = GLES20.glGetError()
            if (err != GLES20.GL_NO_ERROR) {
                Log.e("HimalayanGlRenderer", "glError after drawClouds: $err")
            }
        }
    }

    private fun drawRain(intensity: Float, windVelocity: Float) {
        val activeCount = (maxRainDrops * intensity).toInt().coerceIn(10, maxRainDrops)
        val windDx = windVelocity * 0.04f
        for (i in 0 until activeCount) {
            rainY[i] -= rainSpeed[i]
            rainX[i] += windDx * 0.35f
            if (rainY[i] < -1.05f) {
                rainY[i] = 1.05f
                rainX[i] = Random.nextFloat() * 2f - 1f
            }
            val idx = i * 4
            rainVertices[idx] = rainX[i]
            rainVertices[idx + 1] = rainY[i]
            rainVertices[idx + 2] = rainX[i] + windDx
            rainVertices[idx + 3] = rainY[i] - 0.09f
        }
        rainBuffer.clear()
        rainBuffer.put(rainVertices, 0, activeCount * 4)
        rainBuffer.position(0)

        GLES20.glUseProgram(solidProgram)
        val posHandle = GLES20.glGetAttribLocation(solidProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(solidProgram, "uColor")
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, rainBuffer)
        GLES20.glUniform4f(colorHandle, 0.78f, 0.88f, 1.0f, 0.55f)
        GLES20.glLineWidth(2.0f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, activeCount * 2)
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

    private fun drawSky(top: RgbColor, bottom: RgbColor) {
        GLES20.glUseProgram(skyProgram)
        val posHandle = GLES20.glGetAttribLocation(skyProgram, "aPosition")
        val factorHandle = GLES20.glGetAttribLocation(skyProgram, "aFactor")
        val topHandle = GLES20.glGetUniformLocation(skyProgram, "uTopColor")
        val bottomHandle = GLES20.glGetUniformLocation(skyProgram, "uBottomColor")

        skyBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 12, skyBuffer)

        skyBuffer.position(2)
        GLES20.glEnableVertexAttribArray(factorHandle)
        GLES20.glVertexAttribPointer(factorHandle, 1, GLES20.GL_FLOAT, false, 12, skyBuffer)

        GLES20.glUniform3f(topHandle, top.r, top.g, top.b)
        GLES20.glUniform3f(bottomHandle, bottom.r, bottom.g, bottom.b)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
        if (frameCounter % 120 == 1) {
            val err = GLES20.glGetError()
            if (err != GLES20.GL_NO_ERROR) {
                Log.e("HimalayanGlRenderer", "glError after drawClouds: $err")
            }
        }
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
        if (frameCounter % 120 == 1) {
            val err = GLES20.glGetError()
            if (err != GLES20.GL_NO_ERROR) {
                Log.e("HimalayanGlRenderer", "glError after drawClouds: $err")
            }
        }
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

    private fun drawCloudProgramDiagnosticRect(cx: Float, cy: Float, halfW: Float, halfH: Float) {
        diagRectBuffer.clear()
        diagRectBuffer.put(
            floatArrayOf(
                cx - halfW, cy + halfH,
                cx - halfW, cy - halfH,
                cx + halfW, cy + halfH,
                cx + halfW, cy - halfH
            )
        )
        diagRectBuffer.position(0)
        GLES20.glUseProgram(cloudProgram)
        val posHandle = GLES20.glGetAttribLocation(cloudProgram, "aPosition")
        val diagHandle = GLES20.glGetUniformLocation(cloudProgram, "uDiagnosticMode")
        if (posHandle < 0 || diagHandle < 0) {
            Log.e("HimalayanGlRenderer", "Invalid cloudProgram diag handles: pos=$posHandle, diag=$diagHandle")
            return
        }
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, diagRectBuffer)
        GLES20.glUniform1i(diagHandle, 1)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glUniform1i(diagHandle, 0)
        val err = GLES20.glGetError()
        if (err != GLES20.GL_NO_ERROR) {
            Log.e("HimalayanGlRenderer", "glError after cloudProgram diag rect: $err")
        }
    }

    private fun drawDiagnosticRect(cx: Float, cy: Float, halfW: Float, halfH: Float, r: Float, g: Float, b: Float) {
        diagRectBuffer.clear()
        diagRectBuffer.put(
            floatArrayOf(
                cx - halfW, cy + halfH,
                cx - halfW, cy - halfH,
                cx + halfW, cy + halfH,
                cx + halfW, cy - halfH
            )
        )
        diagRectBuffer.position(0)
        GLES20.glUseProgram(solidProgram)
        val posHandle = GLES20.glGetAttribLocation(solidProgram, "aPosition")
        val colorHandle = GLES20.glGetUniformLocation(solidProgram, "uColor")
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, diagRectBuffer)
        GLES20.glUniform4f(colorHandle, r, g, b, 1f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posHandle)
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
            uniform vec3 uBottomColor;
            void main() {
                vec3 col = mix(uBottomColor, uTopColor, clamp(vFactor, 0.0, 1.0));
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
            uniform vec3 uCloudColor;
            uniform int uDiagnosticMode;

            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(12.9898, 78.233))) * 437.5453);
            }

            float noise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * (3.0 - 2.0 * f);
                return mix(
                    mix(hash(i + vec2(0.0, 0.0)), hash(i + vec2(1.0, 0.0)), u.x),
                    mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x),
                    u.y
                );
            }

            float fbm(vec2 p) {
                float v = 0.0;
                float a = 0.5;
                for (int i = 0; i < 4; i++) {
                    v += a * noise(p);
                    p *= 2.02;
                    a *= 0.5;
                }
                return v;
            }

            void main() {
                if (uDiagnosticMode == 1) {
                    gl_FragColor = vec4(1.0, 0.0, 0.0, 1.0); // Mode A: Solid Red
                    return;
                }
                float skyMask = smoothstep(0.32, 0.70, vUv.y);
                if (uDiagnosticMode == 2) {
                    gl_FragColor = vec4(1.0, 1.0, 1.0, 0.5); // Mode B: 50% White
                    return;
                }
                if (uDiagnosticMode == 3) {
                    gl_FragColor = vec4(vUv.x, vUv.y, 0.0, 1.0); // Mode C: UV RG
                    return;
                }
                vec2 uv = vec2(vUv.x * 2.6 + uTime, vUv.y * 3.4);
                float rawN = fbm(uv) / 0.9375;
                if (uDiagnosticMode == 4) {
                    gl_FragColor = vec4(vec3(rawN), 1.0); // Mode D: Raw FBM
                    return;
                }
                float n = clamp((rawN - 0.30) / 0.40, 0.0, 1.0);
                if (uDiagnosticMode == 5) {
                    gl_FragColor = vec4(vec3(n), 1.0); // Mode E: Normalized FBM
                    return;
                }
                float threshold = mix(0.68, 0.18, uCoverage);
                float cloud = smoothstep(threshold, threshold + 0.22, n);
                float alpha = clamp(cloud * skyMask * 0.88, 0.0, 0.92);
                if (uDiagnosticMode == 6) {
                    gl_FragColor = vec4(vec3(alpha), 1.0);
                    return;
                }
                gl_FragColor = vec4(uCloudColor, alpha);
            }
        """
    }
}
