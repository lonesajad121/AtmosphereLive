package com.atmospherelive

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.atmospherelive.databinding.ActivityEnvironmentControlBinding
import com.atmospherelive.settings.EnvironmentMode
import com.atmospherelive.settings.EnvironmentOverride
import com.atmospherelive.settings.ManualTimeOfDay
import com.atmospherelive.settings.ManualWeatherType
import com.atmospherelive.settings.SettingsManager

class EnvironmentControlActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEnvironmentControlBinding
    private lateinit var settingsManager: SettingsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEnvironmentControlBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settingsManager = SettingsManager(this)
        bindCurrentState()

        binding.applyManualButton.setOnClickListener {
            val selectedTime = when (binding.timeOfDayGroup.checkedRadioButtonId) {
                R.id.timeDawn -> ManualTimeOfDay.DAWN
                R.id.timeMorning -> ManualTimeOfDay.MORNING
                R.id.timeDay -> ManualTimeOfDay.DAY
                R.id.timeEvening -> ManualTimeOfDay.EVENING
                R.id.timeTwilight -> ManualTimeOfDay.TWILIGHT
                R.id.timeNight -> ManualTimeOfDay.NIGHT
                else -> ManualTimeOfDay.DAY
            }
            val selectedWeather = when (binding.weatherTypeGroup.checkedRadioButtonId) {
                R.id.weatherClear -> ManualWeatherType.CLEAR
                R.id.weatherCloudy -> ManualWeatherType.CLOUDY
                R.id.weatherRain -> ManualWeatherType.RAIN
                R.id.weatherSnow -> ManualWeatherType.SNOW
                R.id.weatherFog -> ManualWeatherType.FOG
                R.id.weatherThunderstorm -> ManualWeatherType.THUNDERSTORM
                else -> ManualWeatherType.CLEAR
            }
            settingsManager.saveEnvironmentOverride(
                EnvironmentOverride(
                    mode = EnvironmentMode.CUSTOM,
                    timeOfDay = selectedTime,
                    weatherType = selectedWeather
                )
            )
            Toast.makeText(this, "Applied: $selectedTime + $selectedWeather", Toast.LENGTH_SHORT).show()
            finish()
        }

        val resetAction = {
            settingsManager.saveEnvironmentOverride(EnvironmentOverride(mode = EnvironmentMode.AUTOMATIC))
            Toast.makeText(this, "Restored Automatic Environment", Toast.LENGTH_SHORT).show()
            finish()
        }
        binding.automaticModeButton.setOnClickListener { resetAction() }
        binding.resetAutomaticButton.setOnClickListener { resetAction() }
    }

    private fun bindCurrentState() {
        val current = settingsManager.getEnvironmentOverride()
        binding.currentModeSummary.text = if (current.mode == EnvironmentMode.AUTOMATIC) {
            "Mode: AUTOMATIC (Real Solar & Weather)"
        } else {
            "Mode: ${current.mode.name} (${current.timeOfDay.name} + ${current.weatherType.name})"
        }

        val timeId = when (current.timeOfDay) {
            ManualTimeOfDay.DAWN -> R.id.timeDawn
            ManualTimeOfDay.MORNING -> R.id.timeMorning
            ManualTimeOfDay.DAY -> R.id.timeDay
            ManualTimeOfDay.EVENING -> R.id.timeEvening
            ManualTimeOfDay.TWILIGHT -> R.id.timeTwilight
            ManualTimeOfDay.NIGHT -> R.id.timeNight
        }
        binding.timeOfDayGroup.check(timeId)

        val weatherId = when (current.weatherType) {
            ManualWeatherType.CLEAR -> R.id.weatherClear
            ManualWeatherType.CLOUDY -> R.id.weatherCloudy
            ManualWeatherType.RAIN -> R.id.weatherRain
            ManualWeatherType.SNOW -> R.id.weatherSnow
            ManualWeatherType.FOG -> R.id.weatherFog
            ManualWeatherType.THUNDERSTORM -> R.id.weatherThunderstorm
        }
        binding.weatherTypeGroup.check(weatherId)
    }
}
