package dev.hossain.weatheralert.data

import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.City
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
            // Insert atomically with respect to cancellation. Room can commit the row and then
            // never deliver its id if the caller is cancelled, which would leave a ghost alert we
            // could not identify. Running the insert in a NonCancellable context guarantees the id
            // is handed back so the rollback below can always find the row.
            val addedAlertId =
                try {
                    withContext(NonCancellable) {
                        alertDao.insertAlert(
                            Alert(
                                cityId = city.id,
                                alertCategory = alertCategory,
                                threshold = threshold,
                                notes = notes,
                            ),
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber.e(error, "Failed to insert alert for ${city.cityName}")
                    return Outcome.UnexpectedError
                }

            Timber.d("Added new alert for ${city.cityName} city with ID: $addedAlertId")

            return try {
                // The screen can go away right after the insert; check before spending a request.
                currentCoroutineContext().ensureActive()

                val forecast =
                    weatherRepository.getDailyForecast(
                        alertId = addedAlertId,
                        cityId = city.id,
                        latitude = city.lat,
                        longitude = city.lng,
                        skipCache = true,
                    )

                // Some providers (Open-Meteo) wrap the request in runCatching and turn cancellation
                // into a failure result. Do not report that as a save failure: fall through to the
                // cancellation handler so the placeholder is removed and cancellation propagates.
                currentCoroutineContext().ensureActive()

                when (forecast) {
                    is ApiResult.Success -> {
                        Outcome.Success
                    }

                    is ApiResult.Failure -> {
                        Timber.w("Failed to load the first forecast for alert $addedAlertId: $forecast")
                        deletePlaceholderAlert(addedAlertId)
                        Outcome.ForecastFailure(forecast)
                    }
                }
            } catch (error: CancellationException) {
                // Cancelled after the insert (or during the fetch): still remove the row.
                deletePlaceholderAlert(addedAlertId)
                throw error
            } catch (error: Exception) {
                Timber.e(error, "Unexpected error while loading the first forecast for alert $addedAlertId")
                deletePlaceholderAlert(addedAlertId)
                Outcome.UnexpectedError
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
