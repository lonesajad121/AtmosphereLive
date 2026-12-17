# Changelog

## [0.2.0] - Phase 7: Live Weather Rendering
- **Implemented Effects:** Procedural OpenGL ES 2.0 rain streaks (`GL_LINES`), variable-drift snow particles (`GL_POINTS`), atmospheric fog overlay, and wind-driven cloud layers.
- **Weather Mapping:** Added `WeatherRenderMapper` & `WeatherRenderState` mapping Open-Meteo `WeatherCondition`, `cloudCoverPercent`, `windSpeedKmh`, and `precipitationMm` to render parameters.
- **Performance:** Pre-allocated fixed-size particle arrays and `FloatBuffer`s (zero per-frame allocations); cached weather read throttled to 2s intervals on the dedicated `GlRenderThread`.
- **Known Limitations:** Lightning flash shader and multi-biome landscapes (Forest/Coastal) are deferred to Phase 8.

## [0.1.0] - Phase 4: Initialization
- Initialized independent `AtmosphereLive` Gradle Kotlin DSL project.
- Configured `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`, `jvmTarget = 17`, and `viewBinding = true`.
- Added minimal `MainActivity` skeleton, `.github/workflows/android-build.yml`, and `ASSETS_LICENSE.md`.
