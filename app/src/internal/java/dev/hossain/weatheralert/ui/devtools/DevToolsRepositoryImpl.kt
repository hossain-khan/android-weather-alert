package dev.hossain.weatheralert.ui.devtools

import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AlertHistory
import dev.hossain.weatheralert.db.AlertHistoryDao
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityDao
import dev.hossain.weatheralert.db.CityForecastDao
import dev.hossain.weatheralert.db.UserCityAlert
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import timber.log.Timber
import kotlin.random.Random

/**
 * Implementation of [DevToolsRepository].
 *
 * All test data is marked for easy identification and cleanup:
 * - Test alerts use the `[TEST]` prefix in notes
 * - Test history entries are flagged with `isTest = true`
 *
 * All data operations run against Room DAOs and are safe to call from a background coroutine.
 */
@ContributesBinding(AppScope::class)
@Inject
class DevToolsRepositoryImpl
    constructor(
        private val alertDao: AlertDao,
        private val alertHistoryDao: AlertHistoryDao,
        private val cityDao: CityDao,
        private val cityForecastDao: CityForecastDao,
    ) : DevToolsRepository {
        companion object {
            private const val TEST_PREFIX = "[TEST]"
            private const val MILLIS_IN_DAY = 24 * 60 * 60 * 1000L

            // Random value generation constants for alert history
            private const val MIN_THRESHOLD = 5f
            private const val THRESHOLD_RANGE = 50f
            private const val WEATHER_VALUE_MIN_FACTOR = 0.5
            private const val WEATHER_VALUE_MAX_FACTOR = 2.0
        }

        override suspend fun createTestAlert(
            cityId: Long,
            category: WeatherAlertCategory,
            threshold: Float,
            notes: String,
        ): Long {
            require(threshold > 0) { "Threshold must be positive" }

            val testNotes =
                if (notes.startsWith(TEST_PREFIX)) {
                    notes
                } else {
                    "$TEST_PREFIX $notes"
                }

            val alert =
                Alert(
                    cityId = cityId,
                    alertCategory = category,
                    threshold = threshold,
                    notes = testNotes,
                )

            val alertId = alertDao.insertAlert(alert)
            Timber.tag("DevPortal").d("Created test alert: id=$alertId, cityId=$cityId, category=$category, threshold=$threshold")
            return alertId
        }

        override suspend fun getTestAlerts(): List<UserCityAlert> {
            val allAlerts = alertDao.getAllAlertsWithCities()
            val testAlerts = allAlerts.filter { it.alert.notes.contains(TEST_PREFIX) }
            Timber.tag("DevPortal").d("Found ${testAlerts.size} test alerts out of ${allAlerts.size} total alerts")
            return testAlerts
        }

        override suspend fun getAllAlerts(): List<UserCityAlert> = alertDao.getAllAlertsWithCities()

        override suspend fun getAlertById(alertId: Long): UserCityAlert? = alertDao.getAlertWithCity(alertId)

        override suspend fun deleteTestAlert(alertId: Long) {
            alertDao.deleteAlertById(alertId)
            Timber.tag("DevPortal").d("Deleted test alert: id=$alertId")
        }

        override suspend fun deleteAllTestAlerts(): Int {
            val deletedCount = alertDao.deleteAlertsByNotesPrefix(TEST_PREFIX)
            Timber.tag("DevPortal").d("Deleted $deletedCount test alerts")
            return deletedCount
        }

        override suspend fun getTestAlertCount(): Int = alertDao.getAlertCountByNotesPrefix(TEST_PREFIX)

        override suspend fun generateAlertHistory(
            count: Int,
            startTime: Long,
            endTime: Long,
            cities: List<String>,
            categories: List<WeatherAlertCategory>,
        ): Int {
            require(count > 0) { "Count must be positive" }
            require(startTime < endTime) { "Start time must be before end time" }
            require(cities.isNotEmpty()) { "Cities list cannot be empty" }
            require(categories.isNotEmpty()) { "Categories list cannot be empty" }

            // Test history is not linked to a real alert (nullable FK) and is flagged as test data.
            val historyEntries =
                List(count) {
                    val randomTime = Random.nextLong(startTime, endTime)
                    val randomCity = cities.random()
                    val randomCategory = categories.random()
                    val randomThreshold = Random.nextFloat() * THRESHOLD_RANGE + MIN_THRESHOLD
                    val randomWeatherValue =
                        Random.nextDouble(
                            randomThreshold.toDouble() * WEATHER_VALUE_MIN_FACTOR,
                            randomThreshold.toDouble() * WEATHER_VALUE_MAX_FACTOR,
                        )

                    AlertHistory(
                        alertId = null,
                        triggeredAt = randomTime,
                        weatherValue = randomWeatherValue,
                        thresholdValue = randomThreshold,
                        cityName = randomCity,
                        alertCategory = randomCategory,
                        isTest = true,
                    )
                }

            // Batch insert in a single transaction for performance and atomicity
            alertHistoryDao.insertAll(historyEntries)

            Timber.tag("DevPortal").d("Generated ${historyEntries.size} test alert history entries")
            return historyEntries.size
        }

        override suspend fun getHistoryStats(): HistoryStats {
            val currentTime = System.currentTimeMillis()
            val sevenDaysAgo = currentTime - (7 * MILLIS_IN_DAY)
            val thirtyDaysAgo = currentTime - (30 * MILLIS_IN_DAY)

            // Use SQL aggregate queries for better performance
            val totalCount = alertHistoryDao.getTotalCount()
            val last7DaysCount = alertHistoryDao.getCountSince(sevenDaysAgo)
            val last30DaysCount = alertHistoryDao.getCountSince(thirtyDaysAgo)
            val snowCount = alertHistoryDao.getCountByCategory(WeatherAlertCategory.SNOW_FALL)
            val rainCount = alertHistoryDao.getCountByCategory(WeatherAlertCategory.RAIN_FALL)
            val testCount = alertHistoryDao.getTestCount()

            val stats =
                HistoryStats(
                    totalCount = totalCount,
                    last7DaysCount = last7DaysCount,
                    last30DaysCount = last30DaysCount,
                    snowCount = snowCount,
                    rainCount = rainCount,
                    testCount = testCount,
                )

            Timber.tag("DevPortal").d("History stats: $stats")
            return stats
        }

        override suspend fun getRecentHistory(limit: Int): List<AlertHistory> {
            require(limit > 0) { "Limit must be positive" }
            return alertHistoryDao.getAll().take(limit)
        }

        override suspend fun clearTestHistory(): Int {
            val deletedCount = alertHistoryDao.deleteTestHistory()
            Timber.tag("DevPortal").d("Cleared $deletedCount test history entries")
            return deletedCount
        }

        override suspend fun clearAllHistory(): Int {
            val beforeCount = alertHistoryDao.getTotalCount()
            alertHistoryDao.deleteAll()
            Timber.tag("DevPortal").d("Cleared all $beforeCount history entries")
            return beforeCount
        }

        override suspend fun getForecastCount(): Int = cityForecastDao.getForecastCount()

        override suspend fun clearForecastCache(): Int {
            val deletedCount = cityForecastDao.deleteAllForecasts()
            Timber.tag("DevPortal").d("Cleared $deletedCount cached forecasts")
            return deletedCount
        }

        override suspend fun getCityCount(): Int = cityDao.getCityCount()

        override suspend fun getAlertCount(): Int = alertDao.getAlertCount()

        override suspend fun getHistoryCount(): Int = alertHistoryDao.getTotalCount()

        override suspend fun getSampleCities(limit: Int): List<City> {
            require(limit > 0) { "Limit must be positive" }
            return cityDao.getPopularCities(limit).first()
        }

        override suspend fun searchCities(
            query: String,
            limit: Int,
        ): List<City> {
            require(query.isNotBlank()) { "Search query cannot be blank" }
            require(limit > 0) { "Limit must be positive" }

            val cities = cityDao.searchCitiesByName(query, limit).first()
            Timber.tag("DevPortal").d("Found ${cities.size} cities matching '$query'")
            return cities
        }

        override suspend fun searchCitiesStartingWith(
            query: String,
            limit: Int,
        ): List<City> {
            require(query.isNotBlank()) { "Search query cannot be blank" }
            require(limit > 0) { "Limit must be positive" }

            return cityDao.searchCitiesByNameStartingWith(query, limit).first()
        }

        override suspend fun findCityByNameStartingWith(cityName: String): City? =
            cityDao
                .searchCitiesByNameStartingWith(cityName, limit = 1)
                .first()
                .firstOrNull()

        override suspend fun getPopularCities(limit: Int): List<City> {
            require(limit > 0) { "Limit must be positive" }

            val cities = cityDao.getPopularCities(limit).first()
            Timber.tag("DevPortal").d("Retrieved ${cities.size} popular cities")
            return cities
        }
    }
