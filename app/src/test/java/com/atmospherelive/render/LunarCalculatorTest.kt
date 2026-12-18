package com.atmospherelive.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LunarCalculatorTest {

    private fun utcMillis(year: Int, month1Based: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month1Based - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun newMoon_2026_01_18_hasNearZeroIllumination() {
        val state = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 1, 18, 19, 52))
        assertTrue(state.illuminationFraction < 0.02f)
        assertTrue(state.phaseAngleDeg > 170.0)
    }

    @Test
    fun firstQuarter_2026_01_26_hasHalfIlluminationAndWaxing() {
        val state = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 1, 26, 4, 47))
        assertEquals(0.50f, state.illuminationFraction, 0.03f)
        assertTrue(state.isWaxing)
        assertEquals(90.0, state.elongationDeg, 2.0)
    }

    @Test
    fun fullMoon_2026_02_01_hasNearFullIllumination() {
        val state = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 2, 1, 22, 9))
        assertTrue(state.illuminationFraction > 0.98f)
        assertTrue(state.phaseAngleDeg < 6.0)
    }

    @Test
    fun lastQuarter_2026_02_09_hasHalfIlluminationAndWaning() {
        val state = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 2, 9, 12, 43))
        assertEquals(0.50f, state.illuminationFraction, 0.03f)
        assertFalse(state.isWaxing)
        assertEquals(270.0, state.elongationDeg, 2.0)
    }

    @Test
    fun waxingAndWaningTransitionsAroundNewAndFullMoon() {
        val beforeNew = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 1, 18, 12, 0))
        val afterNew = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 1, 19, 6, 0))
        assertFalse(beforeNew.isWaxing)
        assertTrue(afterNew.isWaxing)

        val beforeFull = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 2, 1, 12, 0))
        val afterFull = LunarCalculator.computeUncached(0.0, 0.0, utcMillis(2026, 2, 2, 12, 0))
        assertTrue(beforeFull.isWaxing)
        assertFalse(afterFull.isWaxing)
    }

    @Test
    fun kupwaraLondonSydney_referencePositionsAndVisibility() {
        // Source: NASA/JPL Horizons DE440
        // Query: COMMAND='301', CENTER='coord@399', COORD_TYPE='GEODETIC', QUANTITIES='4' (airless apparent Az/El), ANG_FORMAT='DEG', UT
        // Timestamp: 2026-12-18T18:00:00 UT | Elevation: 0 m
        val t = utcMillis(2026, 12, 18, 18, 0)

        val kupwara = LunarCalculator.computeUncached(34.5261, 74.2546, t)
        assertEquals(29.6933, kupwara.topocentricAltDeg, 0.6)
        assertEquals(260.2461, kupwara.topocentricAzimuthDeg, 0.8)
        assertTrue(kupwara.moonVisible)

        val london = LunarCalculator.computeUncached(51.5074, -0.1278, t)
        assertEquals(45.7238, london.topocentricAltDeg, 0.6)
        assertEquals(158.3769, london.topocentricAzimuthDeg, 0.8)
        assertTrue(london.moonVisible)

        val sydney = LunarCalculator.computeUncached(-33.8688, 151.2093, t)
        assertEquals(-44.0163, sydney.topocentricAltDeg, 0.6)
        assertEquals(249.1656, sydney.topocentricAzimuthDeg, 0.8)
        assertFalse(sydney.moonVisible)
    }

    @Test
    fun topocentricDiffersFromGeocentricByParallax() {
        val t = utcMillis(2026, 12, 18, 18, 0)
        val kupwara = LunarCalculator.computeUncached(34.5261, 74.2546, t)
        assertTrue(kupwara.horizontalParallaxDeg in 0.85..1.05)
        assertTrue(kupwara.geocentricAltDeg > kupwara.topocentricAltDeg)
    }

    @Test
    fun invalidCoordinates_returnsCompleteSafeHiddenState() {
        val invalid = LunarCalculator.calculate(999.0, -999.0, utcMillis(2026, 12, 18, 18, 0))
        assertFalse(invalid.moonVisible)
        assertEquals(-90.0, invalid.topocentricAltDeg, 0.001)
        assertEquals(-90.0, invalid.geocentricAltDeg, 0.001)
        assertEquals(0f, invalid.moonX, 0.001f)
        assertEquals(-0.15f, invalid.moonY, 0.001f)
    }

    @Test
    fun equatorialCoordinates_kupwaraReference_withinTruncatedMeeusTolerance() {
        // Source: NASA/JPL Horizons DE440 (CENTER='500@399', QUANTITIES='2,10,20,31', ANG_FORMAT='DEG', UT)
        // Note: LunarCalculator uses mean obliquity of date (no nutation/aberration, ~0.005-0.01 deg frame diff vs Horizons Q2/Q31).
        // Measured diffs at 2026-12-18T18:00:00 UT: RA ~0.016 deg, Decl ~0.071 deg, Beta ~0.07 deg, Dist ~266 km, Illum ~0.001.
        val t = utcMillis(2026, 12, 18, 18, 0)
        val kupwara = LunarCalculator.computeUncached(34.5261, 74.2546, t)
        assertEquals(12.1760, kupwara.geocentricRaDeg, 0.25)
        assertEquals(9.6488, kupwara.geocentricDeclDeg, 0.25)
        assertEquals(4.0757355, kupwara.geocentricEclipticLatDeg, 0.25)
        assertEquals(380903.85, kupwara.distanceKm, 600.0)
        assertEquals(0.6564f, kupwara.illuminationFraction, 0.01f)
    }

    @Test
    fun cacheReuseWithinSameMinute_andRecomputeAcrossMinuteBoundary() {
        val t0 = utcMillis(2026, 12, 18, 18, 0)
        val tSameMin = t0 + 30_000L
        val tNextMin = t0 + 60_000L
        val a = LunarCalculator.calculate(34.5261, 74.2546, t0)
        val b = LunarCalculator.calculate(34.5261, 74.2546, tSameMin)
        val c = LunarCalculator.calculate(34.5261, 74.2546, tNextMin)
        assertSame(a, b)
        assertNotSame(a, c)
    }

    @Test
    fun concurrentCalculationsForDifferentLocations_doNotCrossContaminate() {
        val t = utcMillis(2026, 12, 18, 18, 0)
        val pool = Executors.newFixedThreadPool(4)
        val latch = CountDownLatch(20)
        val errors = mutableListOf<Throwable>()
        try {
            repeat(10) {
                pool.submit {
                    try {
                        val k = LunarCalculator.calculate(34.5261, 74.2546, t)
                        assertTrue(k.moonVisible)
                        assertEquals(29.6933, k.topocentricAltDeg, 1.5)
                    } catch (e: Throwable) {
                        synchronized(errors) { errors.add(e) }
                    } finally {
                        latch.countDown()
                    }
                }
                pool.submit {
                    try {
                        val s = LunarCalculator.calculate(-33.8688, 151.2093, t)
                        assertFalse(s.moonVisible)
                        assertEquals(-44.0163, s.topocentricAltDeg, 1.5)
                    } catch (e: Throwable) {
                        synchronized(errors) { errors.add(e) }
                    } finally {
                        latch.countDown()
                    }
                }
            }
            assertTrue(latch.await(5, TimeUnit.SECONDS))
            assertTrue("Concurrent errors: $errors", errors.isEmpty())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun screenCoordinateOrientation_eastNegativeWestPositive() {
        val t = utcMillis(2026, 12, 18, 18, 0)
        val kupwara = LunarCalculator.computeUncached(34.5261, 74.2546, t)
        // Azimuth ~260.7° (West) -> positive HA -> positive moonX
        assertTrue(kupwara.topocentricHaDeg > 0.0)
        assertTrue(kupwara.moonX > 0f)
    }
}
