package com.atmospherelive.render

object RenderConfig {

    const val FPS_HIGH = 60
    const val FPS_BATTERY_SAVER = 30

    fun resolveTargetFps(isBatterySaver: Boolean, preferredFps: Int = FPS_HIGH): Int {
        if (isBatterySaver) return FPS_BATTERY_SAVER
        return if (preferredFps <= FPS_BATTERY_SAVER) FPS_BATTERY_SAVER else FPS_HIGH
    }

    fun frameIntervalMs(targetFps: Int): Long {
        val safeFps = targetFps.coerceIn(15, 60)
        return 1000L / safeFps
    }
}
