package com.vortessence.weather.core.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vortessence.weather.WeatherApplication
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Extension point implemented in Phase 2 (multi-provider refresh) and Phase 5 (Glance widget refresh).
 */
fun interface WeatherSyncRunner {
    suspend fun syncAll(): Boolean
}

class WeatherSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = (applicationContext as? WeatherApplication) ?: return Result.failure()
        val container = app.container
        val settings = container.settingsRepository.getCurrentSettings()
        if (!settings.backgroundRefreshEnabled) {
            return Result.success()
        }
        val succeeded = try {
            container.syncRunner.syncAll()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        return if (succeeded) {
            Result.success()
        } else if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    companion object {
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}

class WeatherSyncScheduler(context: Context) {

    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun ensureHourlySyncScheduled() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<WeatherSyncWorker>(
            repeatInterval = 1L,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
            flexTimeInterval = 15L,
            flexTimeIntervalUnit = TimeUnit.MINUTES,
        )
            .setConstraints(constraints)
            .addTag(WORK_TAG)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelHourlySync() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "vortessence_weather_hourly_sync"
        private const val WORK_TAG = "weather_hourly_sync"
    }
}
