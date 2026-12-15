package dev.hossain.weatheralert.data

import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.City
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Creates an alert and warms its forecast cache.
 *
 * The alert row is inserted first so the forecast can be cached against its id, which means the
 * insert has to be rolled back whenever the forecast cannot be loaded — otherwise the alert list
 * shows an alert the user was told had failed to save.
 *
 * Every failure (each [ApiResult.Failure] type, an unexpected exception, or a cancelled scope)
 * removes the placeholder row, so callers cannot forget the rollback.
 */
class SaveAlertUseCase
    @Inject
    constructor(
        private val alertDao: AlertDao,
        private val weatherRepository: WeatherRepository,
    ) {
        sealed interface Outcome {
            /** Alert persisted and its first forecast cached. */
            data object Success : Outcome

            /** Forecast lookup failed; the placeholder alert has been removed. */
            data class ForecastFailure(
                val failure: ApiResult.Failure<Unit>,
            ) : Outcome

            /** Anything else failed (insert or processing); no alert row remains. */
            data object UnexpectedError : Outcome
        }

        suspend fun save(
            city: City,
            alertCategory: WeatherAlertCategory,
            threshold: Float,
            notes: String,
        ): Outcome {
            val addedAlertId =
                try {
                    alertDao.insertAlert(
                        Alert(
                            cityId = city.id,
                            alertCategory = alertCategory,
                            threshold = threshold,
                            notes = notes,
                        ),
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber.e(error, "Failed to insert alert for ${city.cityName}")
                    return Outcome.UnexpectedError
                }

            Timber.d("Added new alert for ${city.cityName} city with ID: $addedAlertId")

            val forecast: ApiResult<AppForecastData, Unit> =
                try {
                    weatherRepository.getDailyForecast(
                        alertId = addedAlertId,
                        cityId = city.id,
                        latitude = city.lat,
                        longitude = city.lng,
                        skipCache = true,
                    )
                } catch (error: CancellationException) {
                    // The screen can go away mid-save; still remove the placeholder row.
                    deletePlaceholderAlert(addedAlertId)
                    throw error
                } catch (error: Exception) {
                    Timber.e(error, "Unexpected error while loading the first forecast for alert $addedAlertId")
                    deletePlaceholderAlert(addedAlertId)
                    return Outcome.UnexpectedError
                }

            return when (forecast) {
                is ApiResult.Success -> {
                    Outcome.Success
                }

                is ApiResult.Failure -> {
                    Timber.w("Failed to load the first forecast for alert $addedAlertId: $forecast")
                    deletePlaceholderAlert(addedAlertId)
                    Outcome.ForecastFailure(forecast)
                }
            }
        }

        /**
         * Deletes the placeholder alert row.
         *
         * Runs in a [NonCancellable] context so the rollback still happens when the caller's scope
         * is already cancelled, and never throws so a rollback problem cannot mask the original
         * failure.
         */
        private suspend fun deletePlaceholderAlert(alertId: Long) {
            withContext(NonCancellable) {
                try {
                    alertDao.deleteAlertById(alertId)
                } catch (error: Exception) {
                    Timber.e(error, "Failed to roll back alert $alertId after a failed save")
                }
            }
        }
    }
