package dev.hossain.weatheralert.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.google.common.truth.Truth.assertThat
import com.slack.circuit.runtime.screen.Screen
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.WeatherRepository
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.Rain
import dev.hossain.weatheralert.datamodel.Snow
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityForecast
import dev.hossain.weatheralert.di.buildAppDatabase
import dev.hossain.weatheralert.util.Analytics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.reflect.KClass

/**
 * Verifies [WeatherCheckWorker] failure isolation and WorkManager result semantics.
 *
 * A provider error for one city must not skip the remaining cities, and a failed run must never
 * return `Result.failure()` for periodic work, because that permanently cancels the schedule.
 */
@RunWith(RobolectricTestRunner::class)
class WeatherCheckWorkerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "worker-test-${System.nanoTime()}.db"

    private lateinit var database: AppDatabase
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var analytics: RecordingAnalytics
    private var nextCityId = 9_000_000L

    @Before
    fun setUp() {
        database = buildAppDatabase(context, databaseName)
        preferencesManager = PreferencesManager(context)
        analytics = RecordingAnalytics()
        runBlocking { preferencesManager.saveLastWeatherCheckTime(0L) }
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `one failing alert does not skip the remaining alerts`() {
        val repository =
            ScriptedWeatherRepository(
                networkFailure(),
                successForecast(),
            )
        createAlert(WeatherAlertCategory.SNOW_FALL)
        createAlert(WeatherAlertCategory.RAIN_FALL)

        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(repository.requestedAlertIds).hasSize(2)
        // Partial success still records the check time so the UI does not look stale.
        assertThat(runBlocking { preferencesManager.lastWeatherCheckTime.first() }).isGreaterThan(0L)
        assertThat(analytics.workerJobs).isEqualTo(1)
    }

    @Test
    fun `all transient failures ask WorkManager for a retry`() {
        val repository =
            ScriptedWeatherRepository(
                httpFailure(),
                networkFailure(),
                unknownFailure(),
            )
        createAlert(WeatherAlertCategory.SNOW_FALL)
        createAlert(WeatherAlertCategory.RAIN_FALL)
        createAlert(WeatherAlertCategory.SNOW_FALL)

        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.retry())
        assertThat(repository.requestedAlertIds).hasSize(3)
        assertThat(runBlocking { preferencesManager.lastWeatherCheckTime.first() }).isEqualTo(0L)
        assertThat(analytics.successes).isEqualTo(0)
    }

    @Test
    fun `all non-retryable failures keep periodic work scheduled`() {
        val repository = ScriptedWeatherRepository(apiFailure())
        createAlert(WeatherAlertCategory.SNOW_FALL)

        val result = runBlocking { worker(repository).doWork() }

        // Result.failure() would permanently stop the periodic worker.
        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(repository.requestedAlertIds).hasSize(1)
        assertThat(runBlocking { preferencesManager.lastWeatherCheckTime.first() }).isEqualTo(0L)
    }

    @Test
    fun `alert without a cached forecast is still checked`() {
        val repository = ScriptedWeatherRepository(successForecast())
        createAlert(WeatherAlertCategory.SNOW_FALL)

        // Previously requireNotNull(latestCityForecast()) threw before the fetch result was used.
        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(repository.requestedAlertIds).hasSize(1)
    }

    @Test
    fun `unexpected provider exception is treated as a retryable failure`() {
        val repository = ScriptedWeatherRepository(IllegalStateException("provider exploded"))
        createAlert(WeatherAlertCategory.SNOW_FALL)

        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.retry())
        assertThat(repository.requestedAlertIds).hasSize(1)
    }

    @Test
    fun `snoozed alerts are skipped`() {
        val repository = ScriptedWeatherRepository(successForecast())
        createAlert(
            category = WeatherAlertCategory.SNOW_FALL,
            snoozedUntil = System.currentTimeMillis() + 60 * 60 * 1000,
        )
        createAlert(WeatherAlertCategory.RAIN_FALL)

        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(repository.requestedAlertIds).hasSize(1)
    }

    @Test
    fun `failures are attributed to the active provider, not the cached one`() {
        val repository = ScriptedWeatherRepository(httpFailure())
        // The alert was cached with OpenWeather, but the user switched to Tomorrow.io.
        createAlert(
            category = WeatherAlertCategory.SNOW_FALL,
            cachedForecastService = WeatherForecastService.OPEN_WEATHER_MAP,
        )
        runBlocking { preferencesManager.savePreferredWeatherService(WeatherForecastService.TOMORROW_IO) }

        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.retry())
        // The repository fetched with Tomorrow.io, so analytics must not report OpenWeather.
        assertThat(analytics.failures.map { it.first })
            .containsExactly(WeatherForecastService.TOMORROW_IO)
    }

    @Test
    fun `crossing the threshold records alert history`() {
        val repository = ScriptedWeatherRepository(successForecast(snowMillimeters = 5.0))
        val alertId = createAlert(category = WeatherAlertCategory.SNOW_FALL, threshold = 0.5f)

        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        val history = runBlocking { database.alertHistoryDao().getAll() }
        assertThat(history).hasSize(1)
        assertThat(history.single().alertId).isEqualTo(alertId)
        assertThat(history.single().weatherValue).isEqualTo(5.0)
    }

    @Test
    fun `forecast below the threshold records no history`() {
        val repository = ScriptedWeatherRepository(successForecast(snowMillimeters = 5.0))
        createAlert(category = WeatherAlertCategory.SNOW_FALL, threshold = 10.0f)

        runBlocking { worker(repository).doWork() }

        assertThat(runBlocking { database.alertHistoryDao().getTotalCount() }).isEqualTo(0)
    }

    @Test
    fun `no active alerts results in successful work`() {
        val repository = ScriptedWeatherRepository()

        val result = runBlocking { worker(repository).doWork() }

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(repository.requestedAlertIds).isEmpty()
    }

    private fun worker(repository: WeatherRepository): WeatherCheckWorker {
        val workerFactory =
            TestWorkerFactory(
                alertDao = database.alertDao(),
                alertHistoryDao = database.alertHistoryDao(),
                weatherRepository = repository,
                analytics = analytics,
                preferencesManager = preferencesManager,
            )
        return TestListenableWorkerBuilder<WeatherCheckWorker>(context)
            .setWorkerFactory(workerFactory)
            .build()
    }

    private fun createAlert(
        category: WeatherAlertCategory,
        snoozedUntil: Long? = null,
        threshold: Float = 1_000.0f,
        cachedForecastService: WeatherForecastService? = null,
    ): Long =
        runBlocking {
            val cityId = nextCityId++
            database.cityDao().insertCity(
                City(
                    city = "Test City $cityId",
                    cityName = "Test City $cityId",
                    lat = 43.6532,
                    lng = -79.3832,
                    country = "Canada",
                    iso2 = "CA",
                    iso3 = "CAN",
                    provStateName = "Ontario",
                    capital = null,
                    population = 1_000_000,
                    id = cityId,
                ),
            )
            val alertId =
                database.alertDao().insertAlert(
                    Alert(
                        cityId = cityId,
                        alertCategory = category,
                        // High default threshold so the fake forecast never crosses it (no notifications).
                        threshold = threshold,
                        snoozedUntil = snoozedUntil,
                    ),
                )
            cachedForecastService?.let { service ->
                database.forecastDao().insertCityForecast(
                    CityForecast(
                        alertId = alertId,
                        cityId = cityId,
                        latitude = 43.6532,
                        longitude = -79.3832,
                        dailyCumulativeSnow = 0.0,
                        nextDaySnow = 0.0,
                        dailyCumulativeRain = 0.0,
                        nextDayRain = 0.0,
                        forecastSourceService = service,
                        hourlyPrecipitation = emptyList(),
                    ),
                )
            }
            alertId
        }

    private fun successForecast(
        snowMillimeters: Double = 1.0,
        rainMillimeters: Double = 2.0,
    ): ApiResult<AppForecastData, Unit> =
        ApiResult.success(
            AppForecastData(
                snow = Snow(dailyCumulativeSnow = snowMillimeters),
                rain = Rain(dailyCumulativeRain = rainMillimeters),
                hourlyPrecipitation = emptyList(),
            ),
        )

    private fun httpFailure(): ApiResult<AppForecastData, Unit> = ApiResult.httpFailure(500)

    private fun networkFailure(): ApiResult<AppForecastData, Unit> = ApiResult.networkFailure(IOException("offline"))

    private fun apiFailure(): ApiResult<AppForecastData, Unit> = ApiResult.apiFailure()

    private fun unknownFailure(): ApiResult<AppForecastData, Unit> = ApiResult.unknownFailure(IllegalStateException("unexpected payload"))
}

/**
 * Returns scripted results in order and records which alerts were requested.
 * Passing a [Throwable] throws it instead of returning a result.
 */
private class ScriptedWeatherRepository(
    private vararg val results: Any,
) : WeatherRepository {
    val requestedAlertIds = mutableListOf<Long>()

    override suspend fun getDailyForecast(
        alertId: Long,
        cityId: Long,
        latitude: Double,
        longitude: Double,
        skipCache: Boolean,
    ): ApiResult<AppForecastData, Unit> {
        requestedAlertIds += alertId
        check(requestedAlertIds.size <= results.size) {
            "Unexpected forecast request #${requestedAlertIds.size} for alert $alertId"
        }
        return when (val next = results[requestedAlertIds.size - 1]) {
            is Throwable -> {
                throw next
            }

            else -> {
                @Suppress("UNCHECKED_CAST")
                next as ApiResult<AppForecastData, Unit>
            }
        }
    }

    override suspend fun getForecastForService(
        weatherForecastService: WeatherForecastService,
        latitude: Double,
        longitude: Double,
    ): ApiResult<AppForecastData, Unit> = error("Not used by the worker")

    override suspend fun isValidApiKey(
        weatherForecastService: WeatherForecastService,
        apiKey: String,
    ): ApiResult<Boolean, String> = error("Not used by the worker")
}

private class RecordingAnalytics : Analytics {
    var workerJobs = 0
    var successes = 0
    val failures = mutableListOf<Pair<WeatherForecastService, Long>>()

    override suspend fun logScreenView(circuitScreen: KClass<out Screen>) = Unit

    override suspend fun logWorkerJob(
        interval: Long,
        alertsCount: Long,
    ) {
        workerJobs++
    }

    override suspend fun logWorkSuccess() {
        successes++
    }

    override suspend fun logWorkFailed(
        weatherForecastService: WeatherForecastService,
        errorCode: Long,
    ) {
        failures += weatherForecastService to errorCode
    }

    override suspend fun logCityDetails(
        cityId: Long,
        cityName: String,
    ) = Unit

    override suspend fun logAddServiceApiKey(
        weatherForecastService: WeatherForecastService,
        isApiKeyAdded: Boolean,
        initiatedFromApiError: Boolean,
    ) = Unit

    override fun logSendFeedback() = Unit

    override fun logViewTutorial(isComplete: Boolean) = Unit

    override fun logViewServiceExternalUrl(weatherForecastService: WeatherForecastService) = Unit
}
