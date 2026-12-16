package dev.hossain.weatheralert.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.hossain.weatheralert.data.PreferencesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.TimeUnit

internal const val WORKER_LOG_TAG = "Worker-TAG"

internal const val WEATHER_UPDATE_INTERVAL_6_HOURS = 6L
internal const val WEATHER_UPDATE_INTERVAL_12_HOURS = 12L
internal const val WEATHER_UPDATE_INTERVAL_18_HOURS = 18L

/**
 * Default weather update interval in hours.
 */
internal const val DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS = WEATHER_UPDATE_INTERVAL_12_HOURS

/**
 * Supported weather update interval in hours.
 */
internal val supportedWeatherUpdateInterval: List<Long> =
    listOf(
        WEATHER_UPDATE_INTERVAL_6_HOURS,
        WEATHER_UPDATE_INTERVAL_12_HOURS,
        WEATHER_UPDATE_INTERVAL_18_HOURS,
    )

/**
 * The unique work name that uniquely identifies PeriodicWorkRequest to refresh weather data.
 */
internal const val WEATHER_CHECKER_WORKER_ID = "WeatherAlertWork"

/**
 * Worker ID for debug purpose.
 */
internal const val WEATHER_CHECKER_WORKER_DEBUG_ID = "WeatherAlertWork_DEBUG"

/**
 * Enqueue weather check worker to run in background using WorkManager.
 * - https://developer.android.com/topic/libraries/architecture/workmanager
 */
fun scheduleWeatherAlertsWork(
    context: Context,
    updateIntervalHours: Long,
) {
    Timber.tag(WORKER_LOG_TAG).d("Scheduling weather check worker to run every $updateIntervalHours hours")
    val weatherWorker =
        PeriodicWorkRequestBuilder<WeatherCheckWorker>(
            // Check every N hours
            // Must be min 15 minutes (See PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS)
            repeatInterval = updateIntervalHours,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        ).setConstraints(
            Constraints
                .Builder()
                .setRequiresBatteryNotLow(true)
                .setRequiresCharging(false)
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build(),
        ).build()

    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        uniqueWorkName = WEATHER_CHECKER_WORKER_ID,
        existingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.UPDATE,
        request = weatherWorker,
    )
}

/**
 * Single preference-driven scheduling path for startup and settings.
 *
 * Collects the interval flow for as long as the scope lives and re-schedules whenever the saved
 * preference changes. Using one ordered collector avoids a stale startup read overwriting a newer
 * interval saved in Settings.
 */
internal fun CoroutineScope.observeWeatherUpdateIntervalForScheduling(
    context: Context,
    preferencesManager: PreferencesManager,
): Job =
    launch {
        preferencesManager.preferredUpdateInterval
            .distinctUntilChanged()
            .collect { updateIntervalHours ->
                try {
                    scheduleWeatherAlertsWork(context = context, updateIntervalHours = updateIntervalHours)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    // Scheduling must never take the app down (e.g. WorkManager unavailable).
                    Timber.tag(WORKER_LOG_TAG).e(error, "Failed to schedule weather alerts work.")
                }
            }
    }

/**
 * Enqueue one-time weather check using worker for debugging.
 */
fun scheduleOneTimeWeatherAlertWorkerDebug(context: Context) {
    Timber.tag(WORKER_LOG_TAG).d("Scheduling one-time weather check worker for debugging")
    val oneTimeWorkRequest: OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<WeatherCheckWorker>()
            .setConstraints(
                Constraints
                    .Builder()
                    .setRequiresBatteryNotLow(true)
                    .setRequiresCharging(false)
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            ).build()

    val operation: Operation =
        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName = WEATHER_CHECKER_WORKER_DEBUG_ID,
            existingWorkPolicy = ExistingWorkPolicy.REPLACE,
            request = oneTimeWorkRequest,
        )

    operation.state.observeForever { state ->
        Timber.tag(WORKER_LOG_TAG).d("One-time weather check worker state: $state")
    }
}
