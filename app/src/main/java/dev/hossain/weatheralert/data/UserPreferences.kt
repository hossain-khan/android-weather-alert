package dev.hossain.weatheralert.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.hossain.weatheralert.work.supportedWeatherUpdateInterval

/**
 * Preference file name used by [dataStore].
 */
internal const val PREFERENCES_FILE_NAME = "weather_alerts_prefs"

/**
 * Replaces an unreadable preferences file with empty preferences instead of repeatedly failing
 * every read for the lifetime of the process.
 *
 * Without this handler a [androidx.datastore.core.CorruptionException] is treated like a transient
 * I/O error: the app keeps serving default preferences, so the user silently loses the selected
 * provider, update interval, and any user-provided API keys until app data is cleared.
 */
internal val preferencesCorruptionHandler: ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { emptyPreferences() }

/**
 * Extension property to create a DataStore instance with the name "weather_alerts".
 * - [DataStore](https://developer.android.com/topic/libraries/architecture/datastore)
 */
val Context.dataStore by
    preferencesDataStore(
        name = PREFERENCES_FILE_NAME,
        corruptionHandler = preferencesCorruptionHandler,
    )

/**
 * Object to hold user preference keys for the weather alert application.
 */
object UserPreferences {
    /**
     * Preference key for OpenWeatherMap weather service API key provided by user.
     */
    val openWeatherServiceApiKey = stringPreferencesKey("open_weather_service_api_key")

    /**
     * Preference key for Tomorrow.io weather service API key provided by user.
     */
    val tomorrowIoServiceApiKey = stringPreferencesKey("tomorrow_io_weather_service_api_key")

    /**
     * Preference key for WeatherAPI key provided by user.
     */
    val weatherApiServiceApiKey = stringPreferencesKey("weather_api_service_api_key")

    /**
     * Preference key for Visual Crossing weather service API key provided by user.
     */
    val visualCrossingServiceApiKey = stringPreferencesKey("visual_crossing_service_api_key")

    /**
     * Key for storing user preferred weather service provider.
     */
    val preferredWeatherServiceKey = stringPreferencesKey("user_preferred_weather_service_key")

    /**
     * User selected update interval for weather alerts.
     * Supported values are listed in [supportedWeatherUpdateInterval].
     */
    val preferredUpdateIntervalKey = longPreferencesKey("user_preferred_update_interval_key")

    /**
     * Key for storing whether the user has completed the onboarding flow.
     * True indicates the onboarding has been completed.
     */
    val onboardingCompletedKey = booleanPreferencesKey("onboarding_completed_key")

    /**
     * Key for storing the timestamp of the last successful weather check.
     * Used to display when the background worker last checked weather data.
     */
    val lastWeatherCheckTimeKey = longPreferencesKey("last_weather_check_time")

    /**
     * Keys for storing the most recent background weather check failure (issue #660).
     */
    val lastCheckFailureTypeKey = stringPreferencesKey("last_check_failure_type")
    val lastCheckFailureServiceKey = stringPreferencesKey("last_check_failure_service")
    val lastCheckFailureTimestampKey = longPreferencesKey("last_check_failure_timestamp")
    val lastCheckFailureHttpCodeKey = longPreferencesKey("last_check_failure_http_code")

    /**
     * Internal Developer Portal flag to simulate disabled notifications on the Home screen
     * without changing system notification settings (issue #661). Only honored in debug builds.
     */
    val simulateNotificationsDisabledKey = booleanPreferencesKey("simulate_notifications_disabled")
}
