package com.atmospherelive.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class DayPhase {
    DAWN,
    SUNRISE,
    MORNING,
    AFTERNOON,
    GOLDEN_HOUR,
    SUNSET,
    TWILIGHT,
    NIGHT
}

data class RgbColor(val r: Float, val g: Float, val b: Float)

data class DayNightState(
    val phase: DayPhase,
    val skyTop: RgbColor,
    val skyMid: RgbColor,
    val skyBottom: RgbColor,
    val farMountain: RgbColor,
    val midMountain: RgbColor,
    val nearMountain: RgbColor,
    val sunVisible: Boolean,
    val sunX: Float,      // Normalized GL [-0.85, 0.85]
    val sunY: Float,      // Normalized GL [-0.2, 0.75]
    val moonVisible: Boolean,
    val moonX: Float,
    val moonY: Float,
    val starAlpha: Float  // 0f..1f
)

object DayNightCalculator {

    fun classifyPhase(hourFloat: Float): DayPhase {
        val h = ((hourFloat % 24f) + 24f) % 24f
        return when {
            h >= 4.5f && h < 5.75f -> DayPhase.DAWN
            h >= 5.75f && h < 7.0f -> DayPhase.SUNRISE
            h >= 7.0f && h < 12.0f -> DayPhase.MORNING
            h >= 12.0f && h < 16.5f -> DayPhase.AFTERNOON
            h >= 16.5f && h < 18.0f -> DayPhase.GOLDEN_HOUR
            h >= 18.0f && h < 19.25f -> DayPhase.SUNSET
            h >= 19.25f && h < 20.5f -> DayPhase.TWILIGHT
            else -> DayPhase.NIGHT
        }
    }

    fun calculate(hourFloat: Float): DayNightState {
        val h = ((hourFloat % 24f) + 24f) % 24f
        val phase = classifyPhase(h)

        val (skyTop, skyMid, skyBottom, farMtn, midMtn, nearMtn) = when (phase) {
            DayPhase.DAWN -> Palette(
                RgbColor(0.08f, 0.12f, 0.30f),
                RgbColor(0.32f, 0.24f, 0.44f),
                RgbColor(0.55f, 0.34f, 0.44f),
                RgbColor(0.18f, 0.18f, 0.30f),
                RgbColor(0.12f, 0.13f, 0.22f),
                RgbColor(0.07f, 0.08f, 0.14f)
            )
            DayPhase.SUNRISE -> Palette(
                RgbColor(0.14f, 0.28f, 0.58f),
                RgbColor(0.62f, 0.44f, 0.62f),
                RgbColor(0.96f, 0.58f, 0.34f),
                RgbColor(0.32f, 0.30f, 0.45f),
                RgbColor(0.20f, 0.20f, 0.32f),
                RgbColor(0.11f, 0.11f, 0.18f)
            )
            DayPhase.MORNING -> Palette(
                RgbColor(0.14f, 0.48f, 0.85f),
                RgbColor(0.36f, 0.66f, 0.92f),
                RgbColor(0.58f, 0.82f, 0.96f),
                RgbColor(0.42f, 0.56f, 0.74f),
                RgbColor(0.26f, 0.38f, 0.55f),
                RgbColor(0.14f, 0.22f, 0.34f)
            )
            DayPhase.AFTERNOON -> Palette(
                RgbColor(0.11f, 0.44f, 0.82f),
                RgbColor(0.32f, 0.62f, 0.90f),
                RgbColor(0.52f, 0.78f, 0.95f),
                RgbColor(0.38f, 0.52f, 0.70f),
                RgbColor(0.23f, 0.34f, 0.50f),
                RgbColor(0.12f, 0.19f, 0.30f)
            )
            DayPhase.GOLDEN_HOUR -> Palette(
                RgbColor(0.14f, 0.28f, 0.58f),
                RgbColor(0.64f, 0.46f, 0.60f),
                RgbColor(0.96f, 0.64f, 0.34f),
                RgbColor(0.36f, 0.34f, 0.48f),
                RgbColor(0.22f, 0.22f, 0.34f),
                RgbColor(0.11f, 0.12f, 0.20f)
            )
            DayPhase.SUNSET -> Palette(
                RgbColor(0.10f, 0.16f, 0.44f),
                RgbColor(0.62f, 0.36f, 0.56f),
                RgbColor(0.96f, 0.56f, 0.28f),
                RgbColor(0.26f, 0.20f, 0.34f),
                RgbColor(0.16f, 0.14f, 0.25f),
                RgbColor(0.08f, 0.08f, 0.15f)
            )
            DayPhase.TWILIGHT -> Palette(
                RgbColor(0.06f, 0.08f, 0.24f),
                RgbColor(0.24f, 0.18f, 0.38f),
                RgbColor(0.42f, 0.24f, 0.40f),
                RgbColor(0.14f, 0.15f, 0.26f),
                RgbColor(0.09f, 0.10f, 0.19f),
                RgbColor(0.05f, 0.06f, 0.11f)
            )
            DayPhase.NIGHT -> Palette(
                RgbColor(0.03f, 0.05f, 0.13f),
                RgbColor(0.06f, 0.09f, 0.20f),
                RgbColor(0.09f, 0.13f, 0.27f),
                RgbColor(0.10f, 0.13f, 0.23f),
                RgbColor(0.06f, 0.09f, 0.17f),
                RgbColor(0.03f, 0.05f, 0.10f)
            )
        }

        val sunVisible = h in 5.75f..19.25f
        val dayProgress = ((h - 5.75f) / (19.25f - 5.75f)).coerceIn(0f, 1f)
        val sunAngle = dayProgress * PI.toFloat()
        val sunX = -0.75f * cos(sunAngle)
        val sunY = -0.05f + 0.72f * sin(sunAngle)

        val moonVisible = !sunVisible
        val nightProgress = if (h >= 19.25f) {
            (h - 19.25f) / 10.5f
        } else {
            (h + 4.75f) / 10.5f
        }.coerceIn(0f, 1f)
        val moonAngle = nightProgress * PI.toFloat()
        val moonX = -0.65f * cos(moonAngle)
        val moonY = 0.05f + 0.60f * sin(moonAngle)

        val starAlpha = when (phase) {
            DayPhase.NIGHT -> 1.0f
            DayPhase.TWILIGHT, DayPhase.DAWN -> 0.55f
            else -> 0.0f
        }

        return DayNightState(
            phase = phase,
            skyTop = skyTop,
            skyMid = skyMid,
            skyBottom = skyBottom,
            farMountain = farMtn,
            midMountain = midMtn,
            nearMountain = nearMtn,
            sunVisible = sunVisible,
            sunX = sunX,
            sunY = sunY,
            moonVisible = moonVisible,
            moonX = moonX,
            moonY = moonY,
            starAlpha = starAlpha
        )
    }

    private data class Palette(
        val skyTop: RgbColor,
        val skyMid: RgbColor,
        val skyBottom: RgbColor,
        val farMtn: RgbColor,
        val midMtn: RgbColor,
        val nearMtn: RgbColor
    )
}
