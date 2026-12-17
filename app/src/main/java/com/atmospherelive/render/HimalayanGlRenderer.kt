package com.atmospherelive.render

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sin
import kotlin.random.Random

class HimalayanGlRenderer {

    private var skyProgram = 0
    private var solidProgram = 0
    private var discProgram = 0

    private val skyBuffer: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, 1f, 1f,   // top-left (factor 1 = top)
            -1f, -1f, 0f,  // bottom-left (factor 0 = bottom)
            1f, 1f, 1f,    // top-right
            1f, -1f, 0f    // bottom-right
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

    fun onSurfaceCreated() {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        skyProgram = createProgram(SKY_VERTEX_SHADER, SKY_FRAGMENT_SHADER)
        solidProgram = createProgram(SOLID_VERTEX_SHADER, SOLID_FRAGMENT_SHADER)
        discProgram = createProgram(DISC_VERTEX_SHADER, DISC_FRAGMENT_SHADER)
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
    }

    fun drawFrame(state: DayNightState, elapsedSec: Float) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        drawSky(state.skyTop, state.skyBottom)

        if (state.starAlpha > 0.02f) {
            val twinkle = 0.85f + 0.15f * sin(elapsedSec * 2.0f)
            drawStars(state.starAlpha * twinkle)
        }

        if (state.sunVisible) {
            drawCelestialDisc(state.sunX, state.sunY, 0.14f, RgbColor(1.0f, 0.92f, 0.68f))
        }

        if (state.moonVisible) {
            drawCelestialDisc(state.moonX, state.moonY, 0.10f, RgbColor(0.88f, 0.92f, 1.0f))
        }

        drawMountainLayer(farMountainBuffer, 18, state.farMountain)
        drawMountainLayer(midMountainBuffer, 18, state.midMountain)
        drawMountainLayer(nearMountainBuffer, 14, state.nearMountain)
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
        val colorHandle = GLES20.glGetUniformLocation(discProgram, "uColor")

        discBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, discBuffer)

        GLES20.glUniform2f(centerHandle, cx, cy)
        GLES20.glUniform1f(radiusHandle, radius)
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
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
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
                gl_PointSize = 3.5;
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
            uniform vec3 uColor;
            void main() {
                float dist = distance(vPos, uCenter);
                float alpha = smoothstep(uRadius, uRadius * 0.25, dist);
                gl_FragColor = vec4(uColor, alpha);
            }
        """
    }
}
