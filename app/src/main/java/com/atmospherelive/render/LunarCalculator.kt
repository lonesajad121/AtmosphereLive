package com.atmospherelive.render

import com.atmospherelive.location.CoordinateValidator
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

data class LunarState(
    val geocentricRaDeg: Double,
    val geocentricDeclDeg: Double,
    val geocentricAltDeg: Double,
    val distanceKm: Double,
    val horizontalParallaxDeg: Double,
    val topocentricAltDeg: Double,
    val topocentricAzimuthDeg: Double,
    val topocentricHaDeg: Double,
    val elongationDeg: Double,
    val phaseAngleDeg: Double,
    val illuminationFraction: Float,
    val isWaxing: Boolean,
    val moonVisible: Boolean,
    val moonX: Float,
    val moonY: Float,
    val geocentricEclipticLatDeg: Double = 0.0
)

object LunarCalculator {

    private const val DEG_TO_RAD = PI / 180.0
    private const val RAD_TO_DEG = 180.0 / PI
    private const val EARTH_RADIUS_KM = 6378.14
    private const val MOON_RADIUS_KM = 1737.4
    private const val ATMOSPHERIC_REFRACTION_DEG = 0.5667

    private data class CacheEntry(
        val minuteBucket: Long,
        val latitude: Double,
        val longitude: Double,
        val state: LunarState
    )

    @Volatile
    private var cacheEntry: CacheEntry? = null

    fun calculate(latitude: Double, longitude: Double, timeMillis: Long = System.currentTimeMillis()): LunarState {
        if (!CoordinateValidator.isValidCoordinates(latitude, longitude)) {
            return LunarState(
                geocentricRaDeg = 0.0,
                geocentricDeclDeg = 0.0,
                geocentricAltDeg = -90.0,
                distanceKm = 385001.0,
                horizontalParallaxDeg = 0.95,
                topocentricAltDeg = -90.0,
                topocentricAzimuthDeg = 0.0,
                topocentricHaDeg = 0.0,
                elongationDeg = 180.0,
                phaseAngleDeg = 0.0,
                illuminationFraction = 1.0f,
                isWaxing = true,
                moonVisible = false,
                moonX = 0f,
                moonY = -0.15f
            )
        }

        val minuteBucket = timeMillis / 60_000L
        val current = cacheEntry
        if (current != null &&
            current.minuteBucket == minuteBucket &&
            current.latitude == latitude &&
            current.longitude == longitude
        ) {
            return current.state
        }

        synchronized(this) {
            val rechecked = cacheEntry
            if (rechecked != null &&
                rechecked.minuteBucket == minuteBucket &&
                rechecked.latitude == latitude &&
                rechecked.longitude == longitude
            ) {
                return rechecked.state
            }
            val computed = computeUncached(latitude, longitude, timeMillis)
            cacheEntry = CacheEntry(minuteBucket, latitude, longitude, computed)
            return computed
        }
    }

    internal fun computeUncached(latitude: Double, longitude: Double, timeMillis: Long): LunarState {
        val jd = (timeMillis / 86400000.0) + 2440587.5
        val d = jd - 2451545.0

        // Solar elements (USNO / Meeus)
        val g = norm360(357.529 + 0.98560028 * d)
        val q = norm360(280.459 + 0.98564736 * d)
        val lSun = norm360(q + 1.915 * sin(g * DEG_TO_RAD) + 0.020 * sin(2.0 * g * DEG_TO_RAD))
        val e = 23.439 - 0.00000036 * d

        // Lunar elements (Meeus Ch. 47 / Schlyter)
        val lp = norm360(218.316 + 13.176396 * d)
        val mp = norm360(134.963 + 13.064993 * d)
        val f = norm360(93.272 + 13.229350 * d)
        val elongMean = norm360(lp - q)

        val lam = lp +
            6.289 * sin(mp * DEG_TO_RAD) +
            1.274 * sin((2.0 * elongMean - mp) * DEG_TO_RAD) +
            0.658 * sin(2.0 * elongMean * DEG_TO_RAD) +
            0.214 * sin(2.0 * mp * DEG_TO_RAD) -
            0.186 * sin(g * DEG_TO_RAD) -
            0.114 * sin(2.0 * f * DEG_TO_RAD)

        val bet = 5.128 * sin(f * DEG_TO_RAD) +
            0.280 * sin((mp + f) * DEG_TO_RAD) +
            0.277 * sin((mp - f) * DEG_TO_RAD) +
            0.173 * sin((2.0 * elongMean - f) * DEG_TO_RAD)

        val distKm = 385001.0 -
            20905.0 * cos(mp * DEG_TO_RAD) -
            3699.0 * cos((2.0 * elongMean - mp) * DEG_TO_RAD) -
            2956.0 * cos(2.0 * elongMean * DEG_TO_RAD) -
            570.0 * cos(2.0 * mp * DEG_TO_RAD)

        val hpRad = asin((EARTH_RADIUS_KM / distKm).coerceIn(-1.0, 1.0))
        val hpDeg = hpRad * RAD_TO_DEG
        val semiDiameterDeg = asin((MOON_RADIUS_KM / distKm).coerceIn(-1.0, 1.0)) * RAD_TO_DEG

        // Geocentric equatorial (RA, Decl)
        val lamR = lam * DEG_TO_RAD
        val betR = bet * DEG_TO_RAD
        val eR = e * DEG_TO_RAD
        val x = cos(betR) * cos(lamR)
        val y = cos(eR) * cos(betR) * sin(lamR) - sin(eR) * sin(betR)
        val z = sin(eR) * cos(betR) * sin(lamR) + cos(eR) * sin(betR)
        val raGeoDeg = norm360(atan2(y, x) * RAD_TO_DEG)
        val declGeoRad = asin(z.coerceIn(-1.0, 1.0))
        val declGeoDeg = declGeoRad * RAD_TO_DEG

        // Local Sidereal Time & Geocentric Hour Angle
        val gmst = (18.697374558 + 24.06570982441908 * d) % 24.0
        val lstDeg = norm360(gmst * 15.0 + longitude)
        var haGeoDeg = norm360(lstDeg - raGeoDeg)
        if (haGeoDeg > 180.0) haGeoDeg -= 360.0
        val haGeoRad = haGeoDeg * DEG_TO_RAD
        val latRad = latitude * DEG_TO_RAD

        val sinAltGeo = sin(latRad) * sin(declGeoRad) + cos(latRad) * cos(declGeoRad) * cos(haGeoRad)
        val altGeoDeg = asin(sinAltGeo.coerceIn(-1.0, 1.0)) * RAD_TO_DEG

        // Topocentric parallax correction (spherical Earth)
        val sinHp = sin(hpRad)
        val deltaAlphaRad = atan2(
            -cos(latRad) * sinHp * sin(haGeoRad),
            cos(declGeoRad) - cos(latRad) * sinHp * cos(haGeoRad)
        )
        val haTopoRad = haGeoRad - deltaAlphaRad
        var haTopoDeg = haTopoRad * RAD_TO_DEG
        if (haTopoDeg > 180.0) haTopoDeg -= 360.0
        if (haTopoDeg < -180.0) haTopoDeg += 360.0

        val declTopoRad = atan2(
            (sin(declGeoRad) - sin(latRad) * sinHp) * cos(deltaAlphaRad),
            cos(declGeoRad) - cos(latRad) * sinHp * cos(haGeoRad)
        )

        val sinAltTopo = sin(latRad) * sin(declTopoRad) + cos(latRad) * cos(declTopoRad) * cos(haTopoRad)
        val altTopoDeg = asin(sinAltTopo.coerceIn(-1.0, 1.0)) * RAD_TO_DEG

        val azNorthDeg = norm360(
            atan2(
                -sin(haTopoRad),
                tan(declTopoRad) * cos(latRad) - sin(latRad) * cos(haTopoRad)
            ) * RAD_TO_DEG
        )

        // Elongation, phase angle, illumination
        val elongDeg = norm360(lam - lSun)
        val psiDeg = acos((cos(elongDeg * DEG_TO_RAD) * cos(betR)).coerceIn(-1.0, 1.0)) * RAD_TO_DEG
        val phaseAngleDeg = 180.0 - psiDeg
        val illumination = ((1.0 - cos(elongDeg * DEG_TO_RAD) * cos(betR)) * 0.5).toFloat().coerceIn(0f, 1f)
        val isWaxing = elongDeg < 180.0

        val apparentHorizonDeg = -(ATMOSPHERIC_REFRACTION_DEG + semiDiameterDeg)
        val moonVisible = altTopoDeg >= apparentHorizonDeg

        val moonProgress = ((haTopoDeg + 90.0) / 180.0).coerceIn(0.0, 1.0).toFloat()
        val moonX = (moonProgress * 1.5f - 0.75f).coerceIn(-0.85f, 0.85f)
        val moonY = (-0.05f + (altTopoDeg.toFloat() / 65f) * 0.72f).coerceIn(-0.15f, 0.75f)

        return LunarState(
            geocentricRaDeg = raGeoDeg,
            geocentricDeclDeg = declGeoDeg,
            geocentricAltDeg = altGeoDeg,
            distanceKm = distKm,
            horizontalParallaxDeg = hpDeg,
            topocentricAltDeg = altTopoDeg,
            topocentricAzimuthDeg = azNorthDeg,
            topocentricHaDeg = haTopoDeg,
            elongationDeg = elongDeg,
            phaseAngleDeg = phaseAngleDeg,
            illuminationFraction = illumination,
            isWaxing = isWaxing,
            moonVisible = moonVisible,
            moonX = moonX,
            moonY = moonY,
            geocentricEclipticLatDeg = bet
        )
    }

    private fun norm360(deg: Double): Double {
        val m = deg % 360.0
        return if (m < 0.0) m + 360.0 else m
    }
}
