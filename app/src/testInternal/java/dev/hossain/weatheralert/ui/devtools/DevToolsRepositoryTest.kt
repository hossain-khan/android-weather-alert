package dev.hossain.weatheralert.ui.devtools

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AlertHistory
import dev.hossain.weatheralert.db.AlertHistoryDao
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityDao
import dev.hossain.weatheralert.db.CityForecast
import dev.hossain.weatheralert.db.CityForecastDao
import dev.hossain.weatheralert.di.TestDatabaseModule
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests for [DevToolsRepository]. Covers the same operations the Developer Portal screens use.
 */
@RunWith(RobolectricTestRunner::class)
class DevToolsRepositoryTest {
    private lateinit var database: AppDatabase
    private lateinit var alertDao: AlertDao
    private lateinit var alertHistoryDao: AlertHistoryDao
    private lateinit var cityDao: CityDao
    private lateinit var cityForecastDao: CityForecastDao
    private lateinit var repository: DevToolsRepository

    private val context: Context = ApplicationProvider.getApplicationContext()

    companion object {
        private const val MILLIS_IN_DAY = 24 * 60 * 60 * 1000L
        private const val SEVEN_DAYS_IN_MILLIS = 7 * MILLIS_IN_DAY
        private const val THIRTY_DAYS_IN_MILLIS = 30 * MILLIS_IN_DAY
    }

    @Before
    fun setUp() {
        database = TestDatabaseModule.provideInMemoryDatabase(context)
        alertDao = TestDatabaseModule.provideAlertDao(database)
        alertHistoryDao = TestDatabaseModule.provideAlertHistoryDao(database)
        cityDao = TestDatabaseModule.provideCityDao(database)
        cityForecastDao = TestDatabaseModule.provideCityForecastDao(database)

        repository = DevToolsRepositoryImpl(alertDao, alertHistoryDao, cityDao, cityForecastDao)
    }

    @After
    fun tearDown() {
        database.close()
    }

    // Alert operations tests

    @Test
    fun `createTestAlert adds TEST prefix to notes`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)

            val alertId =
                repository.createTestAlert(
                    cityId = 1,
                    category = WeatherAlertCategory.SNOW_FALL,
                    threshold = 10.0f,
                    notes = "Custom note",
                )

            val alert = alertDao.getAlertWithCity(alertId)
            assertThat(alert).isNotNull()
            assertThat(alert!!.alert.notes).isEqualTo("[TEST] Custom note")
        }

    @Test
    fun `createTestAlert does not duplicate TEST prefix`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)

            val alertId =
                repository.createTestAlert(
                    cityId = 1,
                    category = WeatherAlertCategory.RAIN_FALL,
                    threshold = 5.0f,
                    notes = "[TEST] Already prefixed",
                )

            val alert = alertDao.getAlertWithCity(alertId)
            assertThat(alert).isNotNull()
            assertThat(alert!!.alert.notes).isEqualTo("[TEST] Already prefixed")
        }

    @Test
    fun `createTestAlert rejects non-positive threshold`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)

            val zeroResult =
                runCatching {
                    repository.createTestAlert(1, WeatherAlertCategory.SNOW_FALL, 0f, "Invalid")
                }
            val negativeResult =
                runCatching {
                    repository.createTestAlert(1, WeatherAlertCategory.SNOW_FALL, -2f, "Invalid")
                }

            assertThat(zeroResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(negativeResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `getTestAlerts returns only test alerts`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)

            alertDao.insertAlert(
                Alert(
                    cityId = 1,
                    alertCategory = WeatherAlertCategory.SNOW_FALL,
                    threshold = 10.0f,
                    notes = "[TEST] Test alert",
                ),
            )
            alertDao.insertAlert(
                Alert(
                    cityId = 1,
                    alertCategory = WeatherAlertCategory.RAIN_FALL,
                    threshold = 5.0f,
                    notes = "Regular alert",
                ),
            )

            val testAlerts = repository.getTestAlerts()

            assertThat(testAlerts).hasSize(1)
            assertThat(testAlerts[0].alert.notes).contains("[TEST]")
        }

    @Test
    fun `getAllAlerts and getAlertById expose real and test alerts`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)
            val testAlertId = repository.createTestAlert(1, WeatherAlertCategory.SNOW_FALL, 10f, "Test")
            val realAlertId =
                alertDao.insertAlert(
                    Alert(
                        cityId = 1,
                        alertCategory = WeatherAlertCategory.RAIN_FALL,
                        threshold = 5f,
                        notes = "Real alert",
                    ),
                )

            assertThat(repository.getAllAlerts().map { it.alert.id }).containsExactly(testAlertId, realAlertId)
            assertThat(repository.getAlertById(testAlertId)?.alert?.notes).isEqualTo("[TEST] Test")
            assertThat(repository.getAlertById(realAlertId)?.alert?.notes).isEqualTo("Real alert")
            assertThat(repository.getAlertById(999L)).isNull()
        }

    @Test
    fun `deleteTestAlert removes alert by id`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)

            val alertId = repository.createTestAlert(1, WeatherAlertCategory.SNOW_FALL, 10.0f, "Test")

            repository.deleteTestAlert(alertId)

            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `deleteAllTestAlerts removes only test alerts`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)

            repository.createTestAlert(1, WeatherAlertCategory.SNOW_FALL, 10.0f, "Test 1")
            repository.createTestAlert(1, WeatherAlertCategory.RAIN_FALL, 5.0f, "Test 2")
            alertDao.insertAlert(
                Alert(
                    cityId = 1,
                    alertCategory = WeatherAlertCategory.SNOW_FALL,
                    threshold = 15.0f,
                    notes = "Regular alert",
                ),
            )

            val deletedCount = repository.deleteAllTestAlerts()

            assertThat(deletedCount).isEqualTo(2)
            val remainingAlerts = alertDao.getAll()
            assertThat(remainingAlerts).hasSize(1)
            assertThat(remainingAlerts[0].notes).isEqualTo("Regular alert")
        }

    @Test
    fun `getTestAlertCount counts only test alerts`() =
        runTest {
            val city = createTestCity(id = 1, name = "Test City")
            cityDao.insertCity(city)
            repository.createTestAlert(1, WeatherAlertCategory.SNOW_FALL, 10f, "Test 1")
            repository.createTestAlert(1, WeatherAlertCategory.RAIN_FALL, 5f, "Test 2")
            alertDao.insertAlert(Alert(cityId = 1, alertCategory = WeatherAlertCategory.SNOW_FALL, threshold = 15f, notes = "Real"))

            assertThat(repository.getTestAlertCount()).isEqualTo(2)
            assertThat(repository.getAlertCount()).isEqualTo(3)
        }

    // History operations tests

    @Test
    fun `generateAlertHistory works on fresh install without any alerts`() =
        runTest {
            // Fresh DB has cities only, no alerts. Generation must not fail on FK constraints.
            val startTime = System.currentTimeMillis() - THIRTY_DAYS_IN_MILLIS
            val endTime = System.currentTimeMillis()

            val generatedCount =
                repository.generateAlertHistory(
                    count = 10,
                    startTime = startTime,
                    endTime = endTime,
                    cities = listOf("Toronto", "Chicago"),
                    categories = listOf(WeatherAlertCategory.SNOW_FALL, WeatherAlertCategory.RAIN_FALL),
                )

            assertThat(generatedCount).isEqualTo(10)
            val history = alertHistoryDao.getAll()
            assertThat(history).hasSize(10)
            assertThat(history.all { it.isTest }).isTrue()
            assertThat(history.all { it.alertId == null }).isTrue()
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `generateAlertHistory creates correct number of entries within time range`() =
        runTest {
            val startTime = System.currentTimeMillis() - SEVEN_DAYS_IN_MILLIS
            val endTime = System.currentTimeMillis()
            val cities = listOf("New York", "Los Angeles", "Chicago")
            val categories = listOf(WeatherAlertCategory.SNOW_FALL, WeatherAlertCategory.RAIN_FALL)

            val generatedCount =
                repository.generateAlertHistory(
                    count = 10,
                    startTime = startTime,
                    endTime = endTime,
                    cities = cities,
                    categories = categories,
                )

            assertThat(generatedCount).isEqualTo(10)
            val history = alertHistoryDao.getAll()
            assertThat(history).hasSize(10)
            history.forEach { entry ->
                assertThat(entry.triggeredAt).isAtLeast(startTime)
                assertThat(entry.triggeredAt).isAtMost(endTime)
                assertThat(entry.cityName).isIn(cities)
                assertThat(entry.alertCategory).isIn(categories)
                assertThat(entry.isTest).isTrue()
            }
        }

    @Test
    fun `generateAlertHistory validates arguments`() =
        runTest {
            val now = System.currentTimeMillis()
            val invalidRange =
                runCatching {
                    repository.generateAlertHistory(5, now, now - 1000, listOf("Toronto"), listOf(WeatherAlertCategory.SNOW_FALL))
                }
            val invalidCount =
                runCatching {
                    repository.generateAlertHistory(0, now - 1000, now, listOf("Toronto"), listOf(WeatherAlertCategory.SNOW_FALL))
                }
            val emptyCities =
                runCatching {
                    repository.generateAlertHistory(5, now - 1000, now, emptyList(), listOf(WeatherAlertCategory.SNOW_FALL))
                }

            assertThat(invalidRange.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(invalidCount.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(emptyCities.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        }

    @Test
    fun `getHistoryStats returns correct counts including test entries`() =
        runTest {
            val currentTime = System.currentTimeMillis()
            alertHistoryDao.insert(
                createTestHistoryEntry(
                    triggeredAt = currentTime - (3 * MILLIS_IN_DAY),
                    category = WeatherAlertCategory.SNOW_FALL,
                    isTest = false,
                ),
            )
            alertHistoryDao.insert(
                createTestHistoryEntry(
                    triggeredAt = currentTime - (10 * MILLIS_IN_DAY),
                    category = WeatherAlertCategory.RAIN_FALL,
                    isTest = false,
                ),
            )
            alertHistoryDao.insert(
                createTestHistoryEntry(
                    triggeredAt = currentTime - (35 * MILLIS_IN_DAY),
                    category = WeatherAlertCategory.SNOW_FALL,
                    isTest = true,
                ),
            )

            val stats = repository.getHistoryStats()

            assertThat(stats.totalCount).isEqualTo(3)
            assertThat(stats.last7DaysCount).isEqualTo(1)
            assertThat(stats.last30DaysCount).isEqualTo(2)
            assertThat(stats.snowCount).isEqualTo(2)
            assertThat(stats.rainCount).isEqualTo(1)
            assertThat(stats.testCount).isEqualTo(1)
        }

    @Test
    fun `clearTestHistory removes only test history entries`() =
        runTest {
            val now = System.currentTimeMillis()
            repository.generateAlertHistory(
                count = 5,
                startTime = now - SEVEN_DAYS_IN_MILLIS,
                endTime = now,
                cities = listOf("Test City"),
                categories = listOf(WeatherAlertCategory.SNOW_FALL),
            )
            alertHistoryDao.insert(
                createTestHistoryEntry(
                    triggeredAt = now - MILLIS_IN_DAY,
                    category = WeatherAlertCategory.RAIN_FALL,
                    isTest = false,
                ),
            )

            val clearedCount = repository.clearTestHistory()

            assertThat(clearedCount).isEqualTo(5)
            val remaining = alertHistoryDao.getAll()
            assertThat(remaining).hasSize(1)
            assertThat(remaining.single().isTest).isFalse()
            assertThat(remaining.single().alertCategory).isEqualTo(WeatherAlertCategory.RAIN_FALL)
        }

    @Test
    fun `clearAllHistory removes both real and test history`() =
        runTest {
            val now = System.currentTimeMillis()
            repository.generateAlertHistory(
                count = 3,
                startTime = now - SEVEN_DAYS_IN_MILLIS,
                endTime = now,
                cities = listOf("Test City"),
                categories = listOf(WeatherAlertCategory.SNOW_FALL),
            )
            alertHistoryDao.insert(
                createTestHistoryEntry(
                    triggeredAt = now - MILLIS_IN_DAY,
                    category = WeatherAlertCategory.RAIN_FALL,
                    isTest = false,
                ),
            )

            val clearedCount = repository.clearAllHistory()

            assertThat(clearedCount).isEqualTo(4)
            assertThat(alertHistoryDao.getAll()).isEmpty()
        }

    @Test
    fun `getRecentHistory returns newest entries first and respects limit`() =
        runTest {
            val now = System.currentTimeMillis()
            alertHistoryDao.insert(createTestHistoryEntry(triggeredAt = now - 3000, cityName = "Old"))
            alertHistoryDao.insert(createTestHistoryEntry(triggeredAt = now - 1000, cityName = "Newest"))
            alertHistoryDao.insert(createTestHistoryEntry(triggeredAt = now - 2000, cityName = "Middle"))

            val recent = repository.getRecentHistory(limit = 2)

            assertThat(recent.map { it.cityName }).containsExactly("Newest", "Middle").inOrder()
            val invalidLimit = runCatching { repository.getRecentHistory(0) }
            assertThat(invalidLimit.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        }

    // Forecast cache and count tests

    @Test
    fun `forecast cache count and clear operate across all cities`() =
        runTest {
            val city1 = createTestCity(1, "City One")
            val city2 = createTestCity(2, "City Two")
            cityDao.insertCity(city1)
            cityDao.insertCity(city2)
            val alert1 =
                alertDao.insertAlert(
                    Alert(cityId = 1, alertCategory = WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "Real"),
                )
            val alert2 =
                alertDao.insertAlert(
                    Alert(cityId = 2, alertCategory = WeatherAlertCategory.RAIN_FALL, threshold = 5f, notes = "Real"),
                )
            cityForecastDao.insertCityForecast(createForecast(cityId = 1, alertId = alert1))
            cityForecastDao.insertCityForecast(createForecast(cityId = 1, alertId = alert1))
            cityForecastDao.insertCityForecast(createForecast(cityId = 2, alertId = alert2))

            assertThat(repository.getForecastCount()).isEqualTo(3)

            val deleted = repository.clearForecastCache()

            assertThat(deleted).isEqualTo(3)
            assertThat(repository.getForecastCount()).isEqualTo(0)
            assertThat(alertDao.getAll()).hasSize(2)
        }

    @Test
    fun `database counts reflect all tables efficiently`() =
        runTest {
            val city1 = createTestCity(1, "City One")
            val city2 = createTestCity(2, "City Two")
            cityDao.insertCity(city1)
            cityDao.insertCity(city2)
            repository.createTestAlert(1, WeatherAlertCategory.SNOW_FALL, 10f, "Test")
            alertDao.insertAlert(Alert(cityId = 2, alertCategory = WeatherAlertCategory.RAIN_FALL, threshold = 5f, notes = "Real"))
            alertHistoryDao.insert(createTestHistoryEntry(triggeredAt = System.currentTimeMillis(), isTest = true))

            assertThat(repository.getCityCount()).isEqualTo(2)
            assertThat(repository.getAlertCount()).isEqualTo(2)
            assertThat(repository.getHistoryCount()).isEqualTo(1)
            assertThat(repository.getTestAlertCount()).isEqualTo(1)
            assertThat(repository.getHistoryStats().testCount).isEqualTo(1)
        }

    // City operations tests

    @Test
    fun `searchCities returns matching cities`() =
        runTest {
            cityDao.insertCity(createTestCity(1, "New York"))
            cityDao.insertCity(createTestCity(2, "New Orleans"))
            cityDao.insertCity(createTestCity(3, "Los Angeles"))

            val results = repository.searchCities("New", limit = 10)

            assertThat(results).hasSize(2)
            assertThat(results.map { it.cityName }).containsExactly("New York", "New Orleans")
        }

    @Test
    fun `searchCities respects limit`() =
        runTest {
            repeat(15) { index ->
                cityDao.insertCity(createTestCity(index.toLong(), "City $index", population = 1000000 - (index * 1000)))
            }

            val results = repository.searchCities("City", limit = 5)

            assertThat(results).hasSize(5)
        }

    @Test
    fun `searchCitiesStartingWith and findCityByNameStartingWith work`() =
        runTest {
            cityDao.insertCity(createTestCity(1, "Toronto"))
            cityDao.insertCity(createTestCity(2, "Toronto Heights"))
            cityDao.insertCity(createTestCity(3, "Ottawa"))

            val matches = repository.searchCitiesStartingWith("Tor", limit = 10)
            assertThat(matches.map { it.cityName }).containsExactly("Toronto", "Toronto Heights")

            assertThat(repository.findCityByNameStartingWith("Tor")?.cityName).isEqualTo("Toronto")
            assertThat(repository.findCityByNameStartingWith("Zzz")).isNull()
            val blankResult = runCatching { repository.searchCitiesStartingWith(" ", limit = 5) }
            assertThat(blankResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        }

    @Test
    fun `getPopularCities returns cities sorted by population`() =
        runTest {
            cityDao.insertCity(createTestCity(1, "Small City", population = 100000))
            cityDao.insertCity(createTestCity(2, "Large City", population = 5000000))
            cityDao.insertCity(createTestCity(3, "Medium City", population = 1000000))

            val popularCities = repository.getPopularCities(limit = 3)

            assertThat(popularCities).hasSize(3)
            assertThat(popularCities[0].cityName).isEqualTo("Large City")
            assertThat(popularCities[1].cityName).isEqualTo("Medium City")
            assertThat(popularCities[2].cityName).isEqualTo("Small City")
        }

    @Test
    fun `getPopularCities and getSampleCities respect limit`() =
        runTest {
            repeat(10) { index ->
                cityDao.insertCity(createTestCity(index.toLong(), "City $index", population = 1000000 - (index * 1000)))
            }

            assertThat(repository.getPopularCities(limit = 3)).hasSize(3)
            assertThat(repository.getSampleCities(limit = 4).map { it.cityName })
                .containsExactly("City 0", "City 1", "City 2", "City 3")
                .inOrder()
        }

    @Test
    fun `getPopularCities rejects non-positive limit`() =
        runTest {
            val result = runCatching { repository.getPopularCities(0) }
            assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        }

    // Helper functions

    private fun createTestCity(
        id: Long,
        name: String,
        population: Int = 1000000,
    ) = City(
        id = id,
        city = name,
        cityName = name,
        lat = 40.7128,
        lng = -74.0060,
        country = "USA",
        iso2 = "US",
        iso3 = "USA",
        provStateName = "New York",
        capital = null,
        population = population,
    )

    private fun createTestHistoryEntry(
        triggeredAt: Long,
        category: WeatherAlertCategory = WeatherAlertCategory.SNOW_FALL,
        isTest: Boolean = false,
        cityName: String = "Test City",
    ) = AlertHistory(
        alertId = null,
        triggeredAt = triggeredAt,
        weatherValue = 15.0,
        thresholdValue = 10.0f,
        cityName = cityName,
        alertCategory = category,
        isTest = isTest,
    )

    private fun createForecast(
        cityId: Long,
        alertId: Long,
    ) = CityForecast(
        cityId = cityId,
        alertId = alertId,
        latitude = 40.7128,
        longitude = -74.0060,
        dailyCumulativeSnow = 5.0,
        nextDaySnow = 1.0,
        dailyCumulativeRain = 2.0,
        nextDayRain = 0.5,
        forecastSourceService = WeatherForecastService.OPEN_WEATHER_MAP,
        createdAt = System.currentTimeMillis(),
        hourlyPrecipitation = emptyList(),
    )
}
