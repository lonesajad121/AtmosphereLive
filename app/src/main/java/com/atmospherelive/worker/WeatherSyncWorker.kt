package com.atmospherelive.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.atmospherelive.settings.SettingsManager
import com.atmospherelive.weather.WeatherRepository

class WeatherSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = SettingsManager(applicationContext)
        val location = settings.getCachedLocation()
        val repository = WeatherRepository(settings)

        val result = repository.refreshWeather(location.latitude, location.longitude)
        return if (result.isFromCache) Result.retry() else Result.success()
    }
}
