package dev.hossain.weatheralert.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.work.DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS
import dev.hossain.weatheralert.work.supportedWeatherUpdateInterval
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.IOException

/**
 * Manages user preferences using DataStore.
 *
 * @param dataStore Source of user preferences.
 * @param maxRetries Number of quick retries attempted for transient [IOException]s before falling back
 *   to default preferences. Kept small so blocking readers do not stall for long.
 * @param baseRetryDelayMillis Base backoff delay for quick retries. The Nth retry waits `baseRetryDelayMillis * N`.
 * @param giveUpRetryDelayMillis How long to wait before re-reading preferences again after default
 *   preferences were served. Long-lived collectors stay subscribed and recover once storage is readable.
 * @see <a href="https://developer.android.com/topic/libraries/architecture/datastore">DataStore</a>
 */
class PreferencesManager
    internal constructor(
        private val dataStore: DataStore<Preferences>,
        private val maxRetries: Int = DEFAULT_MAX_RETRIES,
        private val baseRetryDelayMillis: Long = DEFAULT_BASE_RETRY_DELAY_MILLIS,
        private val giveUpRetryDelayMillis: Long = DEFAULT_GIVE_UP_RETRY_DELAY_MILLIS,
    ) {
        @Inject
        constructor(context: Context) : this(context.dataStore)

        /**
         * Preferences stream that never fails due to unreadable storage.
         *
         * Default preferences are only emitted after retries are exhausted (or the file is corrupt),
         * never while a retry is still pending. This matters because every reader treats an emission
         * as real user data: emitting defaults on a transient hiccup would silently reset the selected
         * provider, the update interval, or the onboarding flag, and a save made in that window would
         * persist the wrong value.
         *
         * A failing read does not complete the stream either. Once defaults are served, the source is
         * re-subscribed after [giveUpRetryDelayMillis] so long-lived collectors (settings screens) keep
         * receiving updates once storage recovers.
         */
        private val safeDataStoreData: Flow<Preferences> =
            flow {
                var retryCount = 0
                while (true) {
                    var readFailure: IOException? = null
                    dataStore.data
                        .catch { exception ->
                            if (exception is IOException) {
                                readFailure = exception
                            } else {
                                throw exception
                            }
                        }.collect { preferences -> emit(preferences) }

                    val exception = readFailure ?: return@flow

                    if (exception !is CorruptionException && retryCount < maxRetries) {
                        retryCount++
                        val delayMillis = baseRetryDelayMillis * retryCount
                        Timber.w(
                            exception,
                            "Transient error reading user preferences. Retrying in %s ms (%s of %s).",
                            delayMillis,
                            retryCount,
                            maxRetries,
                        )
                        delay(delayMillis)
                    } else {
                        Timber.e(
                            exception,
                            "Unable to read user preferences. Serving defaults and retrying in %s ms.",
                            giveUpRetryDelayMillis,
                        )
                        emit(emptyPreferences())
                        retryCount = 0
                        delay(giveUpRetryDelayMillis)
                    }
                }
            }

        private companion object {
            const val DEFAULT_MAX_RETRIES = 3
            const val DEFAULT_BASE_RETRY_DELAY_MILLIS = 250L
            const val DEFAULT_GIVE_UP_RETRY_DELAY_MILLIS = 60_000L
        }

        /**
         * This use default weather service provider with the highest API limit and good accuracy.
         * Made this default to reduce load on other services that does require API key with daily and monthly limit.
         *
         * See https://github.com/hossain-khan/android-weather-alert/tree/main/service#readme
         */
        private val defaultWeatherForecastService = WeatherForecastService.WEATHER_API

        fun userApiKey(service: WeatherForecastService): Flow<String?> =
            safeDataStoreData
                .map { preferences: Preferences ->
                    when (service) {
                        WeatherForecastService.OPEN_WEATHER_MAP -> preferences[UserPreferences.openWeatherServiceApiKey]
                        WeatherForecastService.TOMORROW_IO -> preferences[UserPreferences.tomorrowIoServiceApiKey]
                        WeatherForecastService.WEATHER_API -> preferences[UserPreferences.weatherApiServiceApiKey]
                        WeatherForecastService.VISUAL_CROSSING -> preferences[UserPreferences.visualCrossingServiceApiKey]
                        else -> throw IllegalStateException("No API key needed for $service")
                    }
                }

        suspend fun saveUserApiKey(
            service: WeatherForecastService,
            apiKey: String,
        ) {
            dataStore.edit { preferences: MutablePreferences ->
                when (service) {
                    WeatherForecastService.OPEN_WEATHER_MAP -> preferences[UserPreferences.openWeatherServiceApiKey] = apiKey
                    WeatherForecastService.TOMORROW_IO -> preferences[UserPreferences.tomorrowIoServiceApiKey] = apiKey
                    WeatherForecastService.WEATHER_API -> preferences[UserPreferences.weatherApiServiceApiKey] = apiKey
                    WeatherForecastService.VISUAL_CROSSING -> preferences[UserPreferences.visualCrossingServiceApiKey] = apiKey
                    else -> throw IllegalStateException("No API key needed for $service")
                }
            }
        }

        /**
         * @see removeApiKey
         */
        suspend fun clearUserApiKeys() {
            dataStore.edit { preferences: MutablePreferences ->
                preferences.remove(UserPreferences.openWeatherServiceApiKey)
                preferences.remove(UserPreferences.tomorrowIoServiceApiKey)
                preferences.remove(UserPreferences.weatherApiServiceApiKey)
                preferences.remove(UserPreferences.visualCrossingServiceApiKey)
            }
        }

        /**
         * @see clearUserApiKeys
         */
        suspend fun removeApiKey(service: WeatherForecastService) {
            when (service) {
                WeatherForecastService.OPEN_WEATHER_MAP -> {
                    dataStore.edit { preferences: MutablePreferences ->
                        preferences.remove(UserPreferences.openWeatherServiceApiKey)
                    }
                }

                WeatherForecastService.TOMORROW_IO -> {
                    dataStore.edit { preferences: MutablePreferences ->
                        preferences.remove(UserPreferences.tomorrowIoServiceApiKey)
                    }
                }

                WeatherForecastService.WEATHER_API -> {
                    dataStore.edit { preferences: MutablePreferences ->
                        preferences.remove(UserPreferences.weatherApiServiceApiKey)
                    }
                }

                WeatherForecastService.VISUAL_CROSSING -> {
                    dataStore.edit { preferences: MutablePreferences ->
                        preferences.remove(UserPreferences.visualCrossingServiceApiKey)
                    }
                }

                else -> {
                    throw IllegalStateException("No API key needed for $service")
                }
            }
        }

        /**
         * Retrieves the active weather service based on user preference.
         * If user has not selected any service, it will return the default service.
         * @see defaultWeatherForecastService
         * @see savePreferredWeatherService
         */
        val preferredWeatherForecastService: Flow<WeatherForecastService> =
            safeDataStoreData
                .map { preferences: Preferences ->
                    preferences[UserPreferences.preferredWeatherServiceKey]?.let { serviceName ->
                        runCatching { WeatherForecastService.valueOf(serviceName) }
                            .onFailure {
                                Timber.w(it, "Unknown weather forecast service: $serviceName, falling back to default")
                            }.getOrDefault(defaultWeatherForecastService)
                    } ?: defaultWeatherForecastService
                }

        /**
         * @see preferredWeatherForecastService
         */
        suspend fun savePreferredWeatherService(service: WeatherForecastService) {
            dataStore.edit { preferences: MutablePreferences ->
                preferences[UserPreferences.preferredWeatherServiceKey] = service.name
            }
        }

        /**
         * Retrieves the user selected update interval for weather alerts.
         *
         * @see savePreferredUpdateInterval
         */
        val preferredUpdateInterval: Flow<Long> =
            safeDataStoreData
                .map { preferences: Preferences ->
                    val interval = preferences[UserPreferences.preferredUpdateIntervalKey]
                    if (interval != null && interval in supportedWeatherUpdateInterval) {
                        interval
                    } else {
                        if (interval != null) {
                            Timber.w("Unsupported update interval: $interval, falling back to default")
                        }
                        DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS
                    }
                }

        /**
         * @see preferredUpdateInterval
         */
        suspend fun savePreferredUpdateInterval(interval: Long) {
            val validInterval =
                if (interval in supportedWeatherUpdateInterval) {
                    interval
                } else {
                    Timber.w("Unsupported update interval: $interval, normalizing to default")
                    DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS
                }
            dataStore.edit { preferences: MutablePreferences ->
                preferences[UserPreferences.preferredUpdateIntervalKey] = validInterval
            }
        }

        /**
         * Retrieves whether the user has completed the onboarding flow.
         *
         * @see setOnboardingCompleted
         */
        val isOnboardingCompleted: Flow<Boolean> =
            safeDataStoreData
                .map { preferences: Preferences ->
                    preferences[UserPreferences.onboardingCompletedKey] ?: false
                }

        /**
         * Sets the onboarding completion status.
         *
         * @see isOnboardingCompleted
         */
        suspend fun setOnboardingCompleted(completed: Boolean) {
            dataStore.edit { preferences: MutablePreferences ->
                preferences[UserPreferences.onboardingCompletedKey] = completed
            }
        }

        /**
         * Saves the timestamp of the last successful weather check.
         *
         * @param timestamp The timestamp in milliseconds when the weather was last checked
         * @see lastWeatherCheckTime
         */
        suspend fun saveLastWeatherCheckTime(timestamp: Long) {
            dataStore.edit { preferences: MutablePreferences ->
                preferences[UserPreferences.lastWeatherCheckTimeKey] = timestamp
            }
        }

        /**
         * Retrieves the timestamp of the last successful weather check.
         * Returns 0 if no check has been performed yet.
         *
         * @see saveLastWeatherCheckTime
         */
        val lastWeatherCheckTime: Flow<Long> =
            safeDataStoreData
                .map { preferences: Preferences ->
                    preferences[UserPreferences.lastWeatherCheckTimeKey] ?: 0L
                }

        /**
         * Persists details about the most recent background weather check failure so the Home
         * screen can warn the user instead of failing silently (issue #660).
         */
        suspend fun saveLastBackgroundCheckFailure(failure: BackgroundCheckFailure) {
            dataStore.edit { preferences: MutablePreferences ->
                preferences[UserPreferences.lastCheckFailureTypeKey] = failure.type.name
                preferences[UserPreferences.lastCheckFailureServiceKey] = failure.serviceName
                preferences[UserPreferences.lastCheckFailureTimestampKey] = failure.timestampMillis
                val code = failure.httpCode
                if (code != null) {
                    preferences[UserPreferences.lastCheckFailureHttpCodeKey] = code.toLong()
                } else {
                    preferences.remove(UserPreferences.lastCheckFailureHttpCodeKey)
                }
            }
        }

        /**
         * Clears the stored background check failure (called on success or user dismissal).
         */
        suspend fun clearLastBackgroundCheckFailure() {
            dataStore.edit { preferences: MutablePreferences ->
                preferences.remove(UserPreferences.lastCheckFailureTypeKey)
                preferences.remove(UserPreferences.lastCheckFailureServiceKey)
                preferences.remove(UserPreferences.lastCheckFailureTimestampKey)
                preferences.remove(UserPreferences.lastCheckFailureHttpCodeKey)
            }
        }

        /**
         * Emits the most recent background weather check failure, or `null` if none is active.
         */
        val lastBackgroundCheckFailure: Flow<BackgroundCheckFailure?> =
            safeDataStoreData
                .map { preferences: Preferences ->
                    val typeName = preferences[UserPreferences.lastCheckFailureTypeKey] ?: return@map null
                    val type =
                        runCatching { BackgroundCheckFailureType.valueOf(typeName) }
                            .getOrNull() ?: return@map null
                    val serviceName = preferences[UserPreferences.lastCheckFailureServiceKey] ?: ""
                    val timestampMillis = preferences[UserPreferences.lastCheckFailureTimestampKey] ?: 0L
                    val httpCode = preferences[UserPreferences.lastCheckFailureHttpCodeKey]?.toInt()
                    BackgroundCheckFailure(
                        type = type,
                        serviceName = serviceName,
                        timestampMillis = timestampMillis,
                        httpCode = httpCode,
                    )
                }

        /**
         * Developer Portal simulation flag for disabled notifications (only honored in debug builds).
         */
        val isNotificationsDisabledSimulated: Flow<Boolean> =
            safeDataStoreData
                .map { preferences: Preferences ->
                    preferences[UserPreferences.simulateNotificationsDisabledKey] ?: false
                }

        /**
         * Sets the Developer Portal simulation flag for disabled notifications.
         */
        suspend fun setSimulateNotificationsDisabled(simulated: Boolean) {
            dataStore.edit { preferences: MutablePreferences ->
                preferences[UserPreferences.simulateNotificationsDisabledKey] = simulated
            }
        }
    }

/**
 * Category of failure recorded by [dev.hossain.weatheralert.work.WeatherCheckWorker].
 */
enum class BackgroundCheckFailureType {
    /** Invalid/missing API key or exhausted quota (HTTP 401/403/429 depending on provider). */
    AUTH_OR_QUOTA,

    /** Other non-retryable API/payload failure. */
    API_ERROR,

    /** Transient network, timeout, HTTP 5xx, or unexpected failure. */
    NETWORK_OR_UNKNOWN,
}

/**
 * Details of the latest background weather check failure surfaced on the Home screen.
 */
data class BackgroundCheckFailure(
    val type: BackgroundCheckFailureType,
    val serviceName: String,
    val timestampMillis: Long,
    val httpCode: Int? = null,
)
