package com.atmospherelive.render

import com.atmospherelive.location.CoordinateValidator
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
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
    val starAlpha: Float,  // 0f..1f
    val moonIllumination: Float = 1f,
    val moonIsWaxing: Boolean = true,
    val moonAltitudeDeg: Float = 0f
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

    fun classifyPhaseByAltitude(sunAltDeg: Double, isAfternoon: Boolean): DayPhase = when {
        sunAltDeg < -6.0 -> DayPhase.NIGHT
        sunAltDeg < -0.833 -> if (isAfternoon) DayPhase.TWILIGHT else DayPhase.DAWN
        sunAltDeg < 4.0 -> if (isAfternoon) DayPhase.SUNSET else DayPhase.SUNRISE
        sunAltDeg < 12.0 -> if (isAfternoon) DayPhase.GOLDEN_HOUR else DayPhase.MORNING
        else -> if (isAfternoon) DayPhase.AFTERNOON else DayPhase.MORNING
    }

    fun calculate(latitude: Double, longitude: Double, timeMillis: Long = System.currentTimeMillis()): DayNightState {
        if (!CoordinateValidator.isValidCoordinates(latitude, longitude)) {
            val cal = Calendar.getInstance().apply { timeInMillis = timeMillis }
            val hourFloat = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f
            return calculate(hourFloat)
        }

        val degToRad = PI / 180.0
        val radToDeg = 180.0 / PI

        val jd = (timeMillis / 86400000.0) + 2440587.5
        val d = jd - 2451545.0

        val g = (357.529 + 0.98560028 * d) % 360.0
        val q = (280.459 + 0.98564736 * d) % 360.0
        val l = q + 1.915 * sin(g * degToRad) + 0.020 * sin(2.0 * g * degToRad)

        val e = 23.439 - 0.00000036 * d
        val ra = atan2(cos(e * degToRad) * sin(l * degToRad), cos(l * degToRad)) * radToDeg
        val decl = asin(sin(e * degToRad) * sin(l * degToRad))

        val gmst = (18.697374558 + 24.06570982441908 * d) % 24.0
        val lst = (gmst * 15.0 + longitude) % 360.0
        var haDeg = ((lst - ra) % 360.0 + 360.0) % 360.0
        if (haDeg > 180.0) haDeg -= 360.0
        val haRad = haDeg * degToRad

        val latRad = latitude * degToRad
        val sinAlt = sin(latRad) * sin(decl) + cos(latRad) * cos(decl) * cos(haRad)
        val sunAltDeg = asin(sinAlt.coerceIn(-1.0, 1.0)) * radToDeg

        val isAfternoon = haDeg >= 0.0
        val phase = classifyPhaseByAltitude(sunAltDeg, isAfternoon)
        val palette = paletteFor(phase)

        val sunVisible = sunAltDeg >= -0.833
        val dayProgress = ((haDeg + 90.0) / 180.0).coerceIn(0.0, 1.0).toFloat()
        val sunX = (dayProgress * 1.5f - 0.75f).coerceIn(-0.85f, 0.85f)
        val sunY = (-0.05f + (sunAltDeg.toFloat() / 65f) * 0.72f).coerceIn(-0.15f, 0.75f)

        val lunar = LunarCalculator.calculate(latitude, longitude, timeMillis)

        val starAlpha = when {
            sunAltDeg <= -6.0 -> 1.0f
            sunAltDeg >= 0.0 -> 0.0f
            else -> ((-sunAltDeg) / 6.0).toFloat().coerceIn(0f, 1f)
        }

        return DayNightState(
            phase = phase,
            skyTop = palette.skyTop,
            skyMid = palette.skyMid,
            skyBottom = palette.skyBottom,
            farMountain = palette.farMtn,
            midMountain = palette.midMtn,
            nearMountain = palette.nearMtn,
            sunVisible = sunVisible,
            sunX = sunX,
            sunY = sunY,
            moonVisible = lunar.moonVisible,
            moonX = lunar.moonX,
            moonY = lunar.moonY,
            starAlpha = starAlpha,
            moonIllumination = lunar.illuminationFraction,
            moonIsWaxing = lunar.isWaxing,
            moonAltitudeDeg = lunar.topocentricAltDeg.toFloat()
        )
    }

    fun calculate(hourFloat: Float): DayNightState {
        val h = ((hourFloat % 24f) + 24f) % 24f
        val phase = classifyPhase(h)
        val palette = paletteFor(phase)

        val sunVisible = h in 5.75f..19.25f
        val dayProgress = ((h - 5.75f) / (19.25f - 5.75f)).coerceIn(0f, 1f)
        val sunAngle = dayProgress * PI.toFloat()
        val sunX = -0.75f * cos(sunAngle)
        val sunY = -0.05f + 0.72f * sin(sunAngle)

        // Lunar altitude/moonrise is not yet implemented; keep existing fallback separate from solar phase.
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
            skyTop = palette.skyTop,
            skyMid = palette.skyMid,
            skyBottom = palette.skyBottom,
            farMountain = palette.farMtn,
            midMountain = palette.midMtn,
            nearMountain = palette.nearMtn,
            sunVisible = sunVisible,
            sunX = sunX,
            sunY = sunY,
            moonVisible = lunar.moonVisible,
            moonX = lunar.moonX,
            moonY = lunar.moonY,
            starAlpha = starAlpha,
            moonIllumination = lunar.illuminationFraction,
            moonIsWaxing = lunar.isWaxing,
            moonAltitudeDeg = lunar.topocentricAltDeg.toFloat()
        )
    }

    private fun paletteFor(phase: DayPhase): Palette = when (phase) {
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

    private data class Palette(
        val skyTop: RgbColor,
        val skyMid: RgbColor,
        val skyBottom: RgbColor,
        val farMtn: RgbColor,
        val midMtn: RgbColor,
        val nearMtn: RgbColor
    )
}
