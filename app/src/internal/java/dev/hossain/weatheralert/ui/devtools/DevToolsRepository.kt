package dev.hossain.weatheralert.ui.devtools

import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.db.AlertHistory
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.UserCityAlert

/**
 * Repository for development tools data operations.
 *
 * This repository is the single source of truth for all data operations needed by the
 * Developer Portal, including creating test alerts, generating history data, inspecting
 * counts, and cleaning up test data. All screens must go through this repository instead
 * of accessing DAOs directly.
 */
interface DevToolsRepository {
    // Alert operations

    /**
     * Creates a test alert with the `[TEST]` prefix in notes.
     *
     * @param cityId The ID of the city from the database
     * @param category The weather alert category (SNOW_FALL or RAIN_FALL)
     * @param threshold The threshold value for the alert (must be positive)
     * @param notes Additional notes (will be prefixed with `[TEST]`)
     * @return The ID of the created alert
     */
    suspend fun createTestAlert(
        cityId: Long,
        category: WeatherAlertCategory,
        threshold: Float,
        notes: String,
    ): Long

    /**
     * Retrieves all test alerts (those with `[TEST]` prefix in notes).
     */
    suspend fun getTestAlerts(): List<UserCityAlert>

    /**
     * Retrieves all alerts with their city data, ordered as stored in the database.
     */
    suspend fun getAllAlerts(): List<UserCityAlert>

    /**
     * Retrieves a single alert and its city, or `null` when it no longer exists.
     */
    suspend fun getAlertById(alertId: Long): UserCityAlert?

    /**
     * Deletes a specific alert by ID.
     */
    suspend fun deleteTestAlert(alertId: Long)

    /**
     * Deletes all test alerts (those with `[TEST]` prefix in notes).
     *
     * @return Number of alerts deleted
     */
    suspend fun deleteAllTestAlerts(): Int

    /**
     * Counts test alerts without loading them into memory.
     */
    suspend fun getTestAlertCount(): Int

    // History operations

    /**
     * Generates random test alert history entries. Entries are not linked to a real alert
     * (`alertId = null`), so generation works on fresh installs and does not require any
     * user alerts to exist.
     *
     * @param count Number of history entries to generate
     * @param startTime Start time in milliseconds
     * @param endTime End time in milliseconds
     * @param cities List of city names to use
     * @param categories List of weather alert categories to use
     * @return Number of history entries created
     */
    suspend fun generateAlertHistory(
        count: Int,
        startTime: Long,
        endTime: Long,
        cities: List<String>,
        categories: List<WeatherAlertCategory>,
    ): Int

    /**
     * Gets statistics about alert history.
     */
    suspend fun getHistoryStats(): HistoryStats

    /**
     * Returns the most recent history entries, newest first.
     */
    suspend fun getRecentHistory(limit: Int): List<AlertHistory>

    /**
     * Clears all alert history entries.
     *
     * The Developer Portal only runs in internal debug builds, where history is test data.
     *
     * @return Number of history entries deleted
     */
    suspend fun clearAllHistory(): Int

    // Forecast cache operations

    /**
     * Counts cached forecasts across all cities.
     */
    suspend fun getForecastCount(): Int

    /**
     * Clears all cached forecasts.
     *
     * @return Number of cached forecasts deleted
     */
    suspend fun clearForecastCache(): Int

    // Database statistics / previews

    /**
     * Counts all cities in the bundled catalogue.
     */
    suspend fun getCityCount(): Int

    /**
     * Counts all user-configured alerts.
     */
    suspend fun getAlertCount(): Int

    /**
     * Counts all alert history entries.
     */
    suspend fun getHistoryCount(): Int

    /**
     * Returns the most popular cities (by population) for sample previews.
     */
    suspend fun getSampleCities(limit: Int): List<City>

    // City operations

    /**
     * Searches for cities by name, ordered by population.
     *
     * @param query The search query (must not be blank)
     * @param limit Maximum number of results to return (default 20)
     */
    suspend fun searchCities(
        query: String,
        limit: Int = 20,
    ): List<City>

    /**
     * Searches for cities whose name starts with the query, ordered by population.
     */
    suspend fun searchCitiesStartingWith(
        query: String,
        limit: Int = 20,
    ): List<City>

    /**
     * Finds the first city whose name starts with [cityName], or `null` if none matches.
     */
    suspend fun findCityByNameStartingWith(cityName: String): City?

    /**
     * Gets popular cities (by population).
     */
    suspend fun getPopularCities(limit: Int = 10): List<City>
}
