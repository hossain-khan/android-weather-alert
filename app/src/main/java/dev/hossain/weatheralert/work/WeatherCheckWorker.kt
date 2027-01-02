package dev.hossain.weatheralert.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.slack.eithernet.ApiResult
import com.slack.eithernet.exceptionOrNull
import dev.hossain.weatheralert.data.BackgroundCheckFailure
import dev.hossain.weatheralert.data.BackgroundCheckFailureType
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.WeatherRepository
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AlertHistory
import dev.hossain.weatheralert.db.AlertHistoryDao
import dev.hossain.weatheralert.db.UserCityAlert
import dev.hossain.weatheralert.notification.triggerNotification
import dev.hossain.weatheralert.ui.addalert.isApiKeyRecoverableHttpFailure
import dev.hossain.weatheralert.ui.serviceConfig
import dev.hossain.weatheralert.util.Analytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Worker to check weather forecast and trigger notification if thresholds are exceeded.
 * Snoozed alerts are skipped during the weather check.
 *
 * **Failure handling:** every alert is evaluated independently. A provider error for one city
 * must not skip the remaining cities, and a failed run must never cancel the periodic schedule.
 * The outcome is aggregated:
 *
 * - at least one alert checked successfully → [androidx.work.ListenableWorker.Result.success]
 *   (partial failures are logged);
 * - every alert failed with a retryable error (HTTP, network, unknown, or an unexpected
 *   exception) → [androidx.work.ListenableWorker.Result.retry];
 * - every alert failed with a non-retryable error (4xx/API) → success, because retrying the
 *   same request cannot help and `Result.failure()` permanently disables periodic work.
 *
 * See additional details on Worker class:
 * - https://developer.android.com/topic/libraries/architecture/workmanager
 * - https://developer.android.com/reference/kotlin/androidx/work/CoroutineWorker
 * - https://developer.android.com/reference/kotlin/androidx/work/WorkManager
 *
 * @param interAlertDelayMillis Spacing between provider requests to avoid rate limiting.
 *   Overridable so tests do not have to wait; production uses [INTER_ALERT_DELAY_MILLIS].
 */
class WeatherCheckWorker
    constructor(
        private val context: Context,
        params: WorkerParameters,
        private val alertDao: AlertDao,
        private val alertHistoryDao: AlertHistoryDao,
        private val weatherRepository: WeatherRepository,
        private val analytics: Analytics,
        private val preferencesManager: PreferencesManager,
        private val interAlertDelayMillis: Long = INTER_ALERT_DELAY_MILLIS,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val allAlerts: List<UserCityAlert> = alertDao.getAllAlertsWithCities()
            // Filter out snoozed alerts - only process alerts that are not snoozed or whose snooze has expired
            val userConfiguredAlerts: List<UserCityAlert> = allAlerts.filter { !it.alert.isSnoozed() }
            val snoozedCount = allAlerts.size - userConfiguredAlerts.size

            val updateIntervalHours = preferencesManager.preferredUpdateInterval.first()
            // Used only for analytics when an alert has no cached forecast yet (first check).
            val activeWeatherService = preferencesManager.preferredWeatherForecastService.first()
            Timber.tag(WORKER_LOG_TAG).d(
                "WeatherCheckWorker: Checking weather forecast " +
                    "for %s alerts (%s snoozed). Updates every %s hours.",
                userConfiguredAlerts.size,
                snoozedCount,
                updateIntervalHours,
            )

            if (userConfiguredAlerts.isEmpty()) {
                Timber.tag(WORKER_LOG_TAG).d("No active (non-snoozed) user configured alerts found.")
                return Result.success()
            }

            logWorkerStarted(updateIntervalHours, userConfiguredAlerts)

            var successCount = 0
            var retryableFailureCount = 0
            var nonRetryableFailureCount = 0
            var recordedFailure: BackgroundCheckFailure? = null

            userConfiguredAlerts.forEachIndexed { index, configuredAlert ->
                val result = checkAlert(configuredAlert, activeWeatherService)
                when (result.outcome) {
                    AlertCheckOutcome.SUCCESS -> successCount++
                    AlertCheckOutcome.RETRYABLE_FAILURE -> retryableFailureCount++
                    AlertCheckOutcome.NON_RETRYABLE_FAILURE -> nonRetryableFailureCount++
                }
                result.failure?.let { candidate ->
                    // Prioritize actionable auth/quota failures over transient errors.
                    if (recordedFailure == null ||
                        (
                            recordedFailure?.type != BackgroundCheckFailureType.AUTH_OR_QUOTA &&
                                candidate.type == BackgroundCheckFailureType.AUTH_OR_QUOTA
                        )
                    ) {
                        recordedFailure = candidate
                    }
                }

                // Space out provider requests, but don't delay after the last alert.
                if (index < userConfiguredAlerts.lastIndex && interAlertDelayMillis > 0) {
                    delay(interAlertDelayMillis)
                }
            }

            Timber.tag(WORKER_LOG_TAG).d(
                "WeatherCheckWorker finished: %s succeeded, %s retryable failures, %s non-retryable failures.",
                successCount,
                retryableFailureCount,
                nonRetryableFailureCount,
            )

            // Save the timestamp and clear any previous failure banner when at least one alert succeeded.
            if (successCount > 0) {
                preferencesManager.saveLastWeatherCheckTime(System.currentTimeMillis())
                preferencesManager.clearLastBackgroundCheckFailure()
            } else {
                recordedFailure?.let { failure ->
                    preferencesManager.saveLastBackgroundCheckFailure(failure)
                }
            }

            if (successCount == userConfiguredAlerts.size) {
                logWorkerCompleted()
            }

            return when {
                // Partial success: retrying would re-check (and re-notify) the alerts that
                // already succeeded, so let the next periodic run handle the failures.
                successCount > 0 -> {
                    Result.success()
                }

                // Nothing succeeded, but the failures are transient: ask WorkManager for a retry.
                retryableFailureCount > 0 -> {
                    Result.retry()
                }

                // Only non-retryable failures (e.g. 4xx/API): retrying cannot help, and
                // Result.failure() would permanently stop the periodic schedule.
                else -> {
                    Result.success()
                }
            }
        }

        /**
         * Checks a single alert and returns what happened. Never throws for provider errors so
         * that one bad city cannot abort the whole run.
         */
        private data class AlertCheckResult(
            val outcome: AlertCheckOutcome,
            val failure: BackgroundCheckFailure? = null,
        )

        private suspend fun checkAlert(
            configuredAlert: UserCityAlert,
            activeWeatherService: WeatherForecastService,
        ): AlertCheckResult {
            val cachedForecastService = configuredAlert.latestCityForecast()?.forecastSourceService
            // The repository fetches with the active provider, so failures must be attributed to
            // it - the cached provider is only metadata and can be stale after a Settings change.
            val alertWeatherService = activeWeatherService
            val serviceName = alertWeatherService.serviceConfig().serviceName
            val nowMillis = System.currentTimeMillis()
            if (cachedForecastService == null) {
                // Newly created/restored alerts may not have a cached forecast yet; the fetch
                // below creates it. This used to throw via requireNotNull().
                Timber.tag(WORKER_LOG_TAG).w(
                    "No cached forecast for alert %s (city: %s). Checking with %s.",
                    configuredAlert.alert.id,
                    configuredAlert.city.cityName,
                    alertWeatherService,
                )
            } else if (cachedForecastService != alertWeatherService) {
                Timber.tag(WORKER_LOG_TAG).d(
                    "Provider changed from %s to %s for alert %s.",
                    cachedForecastService,
                    alertWeatherService,
                    configuredAlert.alert.id,
                )
            }

            val forecastApiResult: ApiResult<AppForecastData, Unit>? =
                try {
                    weatherRepository.getDailyForecast(
                        alertId = configuredAlert.alert.id,
                        cityId = configuredAlert.city.id,
                        latitude = configuredAlert.city.lat,
                        longitude = configuredAlert.city.lng,
                        skipCache = true,
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber.tag(WORKER_LOG_TAG).e(
                        error,
                        "Unexpected error fetching forecast for city: ${configuredAlert.city.cityName} using $alertWeatherService.",
                    )
                    null
                }

            return when (forecastApiResult) {
                null -> {
                    logWorkerFailed(alertWeatherService, 0L)
                    AlertCheckResult(
                        outcome = AlertCheckOutcome.RETRYABLE_FAILURE,
                        failure =
                            BackgroundCheckFailure(
                                type = BackgroundCheckFailureType.NETWORK_OR_UNKNOWN,
                                serviceName = serviceName,
                                timestampMillis = nowMillis,
                            ),
                    )
                }

                is ApiResult.Success -> {
                    try {
                        processForecast(configuredAlert, forecastApiResult.value)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        // A notification/history failure must not turn a successful fetch into a
                        // failed alert check.
                        Timber.tag(WORKER_LOG_TAG).e(
                            error,
                            "Failed to process forecast for alert ${configuredAlert.alert.id}.",
                        )
                    }
                    AlertCheckResult(outcome = AlertCheckOutcome.SUCCESS)
                }

                is ApiResult.Failure.HttpFailure -> {
                    val code = forecastApiResult.code
                    logWorkerFailed(alertWeatherService, code.toLong())
                    Timber.tag(WORKER_LOG_TAG).e(
                        forecastApiResult.exceptionOrNull(),
                        "HttpFailure: Failed to fetch forecast for city: ${configuredAlert.city.cityName} using $alertWeatherService.",
                    )
                    val isAuthOrQuota = isApiKeyRecoverableHttpFailure(alertWeatherService, code)
                    AlertCheckResult(
                        outcome = AlertCheckOutcome.RETRYABLE_FAILURE,
                        failure =
                            BackgroundCheckFailure(
                                type =
                                    if (isAuthOrQuota) {
                                        BackgroundCheckFailureType.AUTH_OR_QUOTA
                                    } else {
                                        BackgroundCheckFailureType.NETWORK_OR_UNKNOWN
                                    },
                                serviceName = serviceName,
                                timestampMillis = nowMillis,
                                httpCode = code,
                            ),
                    )
                }

                is ApiResult.Failure.ApiFailure -> {
                    // 4xx/bad payload: retrying the same request cannot help.
                    Timber.tag(WORKER_LOG_TAG).e(
                        forecastApiResult.exceptionOrNull(),
                        "ApiFailure: Failed to fetch forecast for city: ${configuredAlert.city.cityName} using $alertWeatherService.",
                    )
                    AlertCheckResult(
                        outcome = AlertCheckOutcome.NON_RETRYABLE_FAILURE,
                        failure =
                            BackgroundCheckFailure(
                                type = BackgroundCheckFailureType.API_ERROR,
                                serviceName = serviceName,
                                timestampMillis = nowMillis,
                            ),
                    )
                }

                is ApiResult.Failure.NetworkFailure -> {
                    Timber.tag(WORKER_LOG_TAG).e(
                        forecastApiResult.exceptionOrNull(),
                        "NetworkFailure: Failed to fetch forecast for city: ${configuredAlert.city.cityName} using $alertWeatherService.",
                    )
                    AlertCheckResult(
                        outcome = AlertCheckOutcome.RETRYABLE_FAILURE,
                        failure =
                            BackgroundCheckFailure(
                                type = BackgroundCheckFailureType.NETWORK_OR_UNKNOWN,
                                serviceName = serviceName,
                                timestampMillis = nowMillis,
                            ),
                    )
                }

                is ApiResult.Failure.UnknownFailure -> {
                    logWorkerFailed(alertWeatherService, 0L)
                    Timber.tag(WORKER_LOG_TAG).e(
                        forecastApiResult.exceptionOrNull(),
                        "UnknownFailure: Failed to fetch forecast for city: ${configuredAlert.city.cityName} using $alertWeatherService.",
                    )
                    AlertCheckResult(
                        outcome = AlertCheckOutcome.RETRYABLE_FAILURE,
                        failure =
                            BackgroundCheckFailure(
                                type = BackgroundCheckFailureType.NETWORK_OR_UNKNOWN,
                                serviceName = serviceName,
                                timestampMillis = nowMillis,
                            ),
                    )
                }
            }
        }

        /**
         * Triggers a notification and records history when the forecast crosses the alert threshold.
         */
        private suspend fun processForecast(
            configuredAlert: UserCityAlert,
            forecast: AppForecastData,
        ) {
            // Prefer the next-24h cumulative forecast; fall back to tomorrow's forecast when the
            // next 24 hours are dry for that precipitation type.
            // Both values are canonical millimetres (see AppForecastData).
            val snowTomorrow =
                when {
                    forecast.snow.dailyCumulativeSnow > 0.0 -> forecast.snow.dailyCumulativeSnow
                    else -> forecast.snow.nextDaySnow
                }
            val rainTomorrow =
                when {
                    forecast.rain.dailyCumulativeRain > 0.0 -> forecast.rain.dailyCumulativeRain
                    else -> forecast.rain.nextDayRain
                }

            Timber.tag(WORKER_LOG_TAG).d("${configuredAlert.city.cityName} Forecast: Snow: $snowTomorrow, Rain: $rainTomorrow")

            val forecastValue =
                when (configuredAlert.alert.alertCategory) {
                    WeatherAlertCategory.SNOW_FALL -> snowTomorrow
                    WeatherAlertCategory.RAIN_FALL -> rainTomorrow
                }

            if (forecastValue <= configuredAlert.alert.threshold) return

            triggerNotification(
                context = context,
                userAlertId = configuredAlert.alert.id,
                notificationTag = configuredAlert.toNotificationTag(),
                alertCategory = configuredAlert.alert.alertCategory,
                currentValue = forecastValue,
                thresholdValue = configuredAlert.alert.threshold,
                cityName = configuredAlert.city.city,
                reminderNotes = configuredAlert.alert.notes,
            )

            try {
                alertHistoryDao.insert(
                    AlertHistory(
                        alertId = configuredAlert.alert.id,
                        triggeredAt = System.currentTimeMillis(),
                        weatherValue = forecastValue,
                        thresholdValue = configuredAlert.alert.threshold,
                        cityName = configuredAlert.city.city,
                        alertCategory = configuredAlert.alert.alertCategory,
                    ),
                )
            } catch (error: Exception) {
                Timber.tag(WORKER_LOG_TAG).e(
                    error,
                    "Failed to log alert history for alert ${configuredAlert.alert.id}",
                )
                // Continue processing - don't fail the worker just because history logging failed
            }
        }

        private suspend fun logWorkerFailed(
            weatherForecastService: WeatherForecastService,
            errorCode: Long,
        ) {
            analytics.logWorkFailed(weatherForecastService, errorCode)
        }

        private suspend fun logWorkerStarted(
            updateInterval: Long,
            userConfiguredAlerts: List<UserCityAlert>,
        ) {
            // Log worker initiative to ensure the worker is working fine
            analytics.logWorkerJob(
                interval = updateInterval,
                alertsCount = userConfiguredAlerts.size.toLong(),
            )
        }

        private suspend fun logWorkerCompleted() {
            analytics.logWorkSuccess()
        }

        private enum class AlertCheckOutcome {
            SUCCESS,
            RETRYABLE_FAILURE,
            NON_RETRYABLE_FAILURE,
        }
    }

/**
 * Delay between provider requests within a single worker run, to avoid rate limiting.
 */
internal const val INTER_ALERT_DELAY_MILLIS = 2_000L
