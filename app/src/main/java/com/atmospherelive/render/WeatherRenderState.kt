package com.atmospherelive.render

import com.atmospherelive.weather.WeatherCondition
import com.atmospherelive.weather.WeatherData

enum class WeatherEffectType {
    NONE,
    CLOUDY,
    FOG,
    RAIN,
    SNOW,
    THUNDERSTORM
}

data class WeatherRenderState(
    val effectType: WeatherEffectType = WeatherEffectType.NONE,
    val rainIntensity: Float = 0f,     // 0f..1f
    val snowIntensity: Float = 0f,     // 0f..1f
    val fogDensity: Float = 0f,        // 0f..0.75f
    val cloudCoverage: Float = 0f,     // 0f..1f
    val windVelocity: Float = 0.05f,   // normalized horizontal drift
    val sunDimFactor: Float = 0f,      // 0f..0.65f
    val lightningEnabled: Boolean = false,
    val windDirectionDeg: Int? = null
)

object WeatherRenderMapper {

    fun fromWeatherData(weather: WeatherData?): WeatherRenderState {
        if (weather == null) return WeatherRenderState()

        val cloudNorm = (weather.cloudCoverPercent.coerceIn(0, 100)) / 100f
        val windNorm = (weather.windSpeedKmh.toFloat().coerceIn(0f, 80f) / 80f) * 0.6f + 0.04f
        val windDir = weather.windDirectionDeg.coerceIn(0, 360)
        val precipFactor = (weather.precipitationMm.toFloat().coerceIn(0f, 10f) / 10f)

        return when (weather.condition) {
            WeatherCondition.CLEAR -> WeatherRenderState(
                effectType = WeatherEffectType.NONE,
                cloudCoverage = (cloudNorm * 0.25f).coerceIn(0f, 0.25f),
                windVelocity = windNorm,
                sunDimFactor = 0f
            )
            WeatherCondition.PARTLY_CLOUDY -> WeatherRenderState(
                effectType = WeatherEffectType.CLOUDY,
                cloudCoverage = cloudNorm.coerceIn(0.25f, 0.6f),
                windVelocity = windNorm,
                sunDimFactor = 0.20f
            )
            WeatherCondition.CLOUDY -> WeatherRenderState(
                effectType = WeatherEffectType.CLOUDY,
                cloudCoverage = cloudNorm.coerceIn(0.60f, 1.0f),
                windVelocity = windNorm,
                sunDimFactor = 0.45f
            )
            WeatherCondition.FOG -> WeatherRenderState(
                effectType = WeatherEffectType.FOG,
                fogDensity = 0.58f,
                cloudCoverage = cloudNorm.coerceIn(0.4f, 0.85f),
                windVelocity = windNorm * 0.5f,
                sunDimFactor = 0.55f
            )
            WeatherCondition.RAIN -> WeatherRenderState(
                effectType = WeatherEffectType.RAIN,
                rainIntensity = (0.45f + precipFactor * 0.35f).coerceIn(0.35f, 0.80f),
                cloudCoverage = cloudNorm.coerceIn(0.70f, 1.0f),
                windVelocity = windNorm,
                sunDimFactor = 0.50f
            )
            WeatherCondition.HEAVY_RAIN -> WeatherRenderState(
                effectType = WeatherEffectType.RAIN,
                rainIntensity = 1.0f,
                cloudCoverage = 1.0f,
                windVelocity = windNorm * 1.25f,
                sunDimFactor = 0.65f
            )
            WeatherCondition.SNOW -> WeatherRenderState(
                effectType = WeatherEffectType.SNOW,
                snowIntensity = (0.45f + precipFactor * 0.35f).coerceIn(0.35f, 0.80f),
                cloudCoverage = cloudNorm.coerceIn(0.65f, 1.0f),
                windVelocity = windNorm * 0.8f,
                sunDimFactor = 0.45f
            )
            WeatherCondition.HEAVY_SNOW -> WeatherRenderState(
                effectType = WeatherEffectType.SNOW,
                snowIntensity = 1.0f,
                cloudCoverage = 1.0f,
                windVelocity = windNorm,
                sunDimFactor = 0.60f
            )
            WeatherCondition.THUNDERSTORM -> WeatherRenderState(
                effectType = WeatherEffectType.THUNDERSTORM,
                rainIntensity = 1.0f,
                cloudCoverage = 1.0f,
                windVelocity = windNorm * 1.3f,
                sunDimFactor = 0.65f,
                lightningEnabled = true
            )
        }.copy(windDirectionDeg = windDir).let { base ->
            if (base.effectType == WeatherEffectType.NONE || base.effectType == WeatherEffectType.CLOUDY) {
                val mistDensity = if (weather.relativeHumidity >= 90 && weather.windSpeedKmh < 12.0) {
                    ((weather.relativeHumidity - 90) / 10f * 0.25f).coerceIn(0f, 0.25f)
                } else 0f
                if (mistDensity > base.fogDensity) base.copy(fogDensity = mistDensity) else base
            } else {
                base
            }
        }
    }

    fun interpolate(from: WeatherRenderState, to: WeatherRenderState, fraction: Float): WeatherRenderState {
        val t = fraction.coerceIn(0f, 1f)
        fun lerp(a: Float, b: Float) = a + (b - a) * t
        return WeatherRenderState(
            effectType = if (t < 0.5f) from.effectType else to.effectType,
            rainIntensity = lerp(from.rainIntensity, to.rainIntensity),
            snowIntensity = lerp(from.snowIntensity, to.snowIntensity),
            fogDensity = lerp(from.fogDensity, to.fogDensity),
            cloudCoverage = lerp(from.cloudCoverage, to.cloudCoverage),
            windVelocity = lerp(from.windVelocity, to.windVelocity),
            sunDimFactor = lerp(from.sunDimFactor, to.sunDimFactor),
            lightningEnabled = if (t < 0.5f) from.lightningEnabled else to.lightningEnabled
        )
    }
}
