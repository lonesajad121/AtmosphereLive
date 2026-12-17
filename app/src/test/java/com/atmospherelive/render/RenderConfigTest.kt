package com.atmospherelive.render

import org.junit.Assert.assertEquals
import org.junit.Test

class RenderConfigTest {

    @Test
    fun resolveTargetFps_capsAt30WhenBatterySaverEnabled() {
        assertEquals(30, RenderConfig.resolveTargetFps(isBatterySaver = true, preferredFps = 60))
    }

    @Test
    fun resolveTargetFps_returns60WhenNormalAndPreferred60() {
        assertEquals(60, RenderConfig.resolveTargetFps(isBatterySaver = false, preferredFps = 60))
    }

    @Test
    fun frameIntervalMs_calculatesExpectedMillis() {
        assertEquals(16L, RenderConfig.frameIntervalMs(60))
        assertEquals(33L, RenderConfig.frameIntervalMs(30))
    }
}
