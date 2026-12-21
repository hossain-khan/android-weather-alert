package dev.hossain.weatheralert.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/**
 * Verifies that [SaveAlertUseCase] never leaves the placeholder alert row behind.
 *
 * The alert is inserted before the first forecast so the cache can reference its id. Any failure
 * after that point must delete the row, otherwise the list shows a ghost alert for a save the user
 * was told had failed.
 */
@RunWith(RobolectricTestRunner::class)
class SaveAlertUseCaseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private lateinit var database: AppDatabase
    private lateinit var alertDao: AlertDao
    private lateinit var city: City
    private var nextCityId = 9_000_000L

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        alertDao = database.alertDao()
        city = insertCity()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `successful save keeps the alert`() =
        runBlocking {
            val useCase = SaveAlertUseCase(alertDao, FakeWeatherRepository(result = successForecast()))

            val outcome = useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "boots")

            assertThat(outcome).isEqualTo(SaveAlertUseCase.Outcome.Success)
            val alerts = alertDao.getAll()
            assertThat(alerts).hasSize(1)
            assertThat(alerts.single().notes).isEqualTo("boots")
        }

    @Test
    fun `api failure rolls back the placeholder alert`() =
        runBlocking {
            val useCase = SaveAlertUseCase(alertDao, FakeWeatherRepository(result = ApiResult.apiFailure()))

            val outcome = useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")

            assertThat(outcome).isInstanceOf(SaveAlertUseCase.Outcome.ForecastFailure::class.java)
            assertThat((outcome as SaveAlertUseCase.Outcome.ForecastFailure).failure)
                .isInstanceOf(ApiResult.Failure.ApiFailure::class.java)
            // This used to leave the alert behind.
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `http failure rolls back the placeholder alert`() =
        runBlocking {
            val useCase = SaveAlertUseCase(alertDao, FakeWeatherRepository(result = ApiResult.httpFailure(500)))

            val outcome = useCase.save(city, WeatherAlertCategory.RAIN_FALL, threshold = 5f, notes = "")

            val failure = (outcome as SaveAlertUseCase.Outcome.ForecastFailure).failure
            assertThat(failure).isInstanceOf(ApiResult.Failure.HttpFailure::class.java)
            assertThat((failure as ApiResult.Failure.HttpFailure).code).isEqualTo(500)
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `network failure rolls back the placeholder alert`() =
        runBlocking {
            val useCase =
                SaveAlertUseCase(alertDao, FakeWeatherRepository(result = ApiResult.networkFailure(IOException("offline"))))

            val outcome = useCase.save(city, WeatherAlertCategory.RAIN_FALL, threshold = 5f, notes = "")

            assertThat((outcome as SaveAlertUseCase.Outcome.ForecastFailure).failure)
                .isInstanceOf(ApiResult.Failure.NetworkFailure::class.java)
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `unknown failure rolls back the placeholder alert`() =
        runBlocking {
            val useCase =
                SaveAlertUseCase(
                    alertDao,
                    FakeWeatherRepository(result = ApiResult.unknownFailure(IllegalStateException("bad payload"))),
                )

            val outcome = useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")

            assertThat((outcome as SaveAlertUseCase.Outcome.ForecastFailure).failure)
                .isInstanceOf(ApiResult.Failure.UnknownFailure::class.java)
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `unexpected exception rolls back the placeholder alert`() =
        runBlocking {
            val useCase = SaveAlertUseCase(alertDao, FakeWeatherRepository(error = IllegalStateException("boom")))

            val outcome = useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")

            assertThat(outcome).isEqualTo(SaveAlertUseCase.Outcome.UnexpectedError)
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `insert failure leaves no alert behind`() =
        runBlocking {
            val failingDao = ToggleableAlertDao(alertDao).apply { failInsert = true }
            val useCase = SaveAlertUseCase(failingDao, FakeWeatherRepository(result = successForecast()))

            val outcome = useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")

            assertThat(outcome).isEqualTo(SaveAlertUseCase.Outcome.UnexpectedError)
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `cancellation right after the insert rolls back the placeholder alert`() =
        runBlocking {
            val saveJob = Job()
            val cancellingDao =
                object : AlertDao by alertDao {
                    override suspend fun insertAlert(alert: Alert): Long {
                        val alertId = alertDao.insertAlert(alert)
                        // Room committed the row; the caller is cancelled before the id is used.
                        saveJob.cancel()
                        return alertId
                    }
                }
            val useCase = SaveAlertUseCase(cancellingDao, FakeWeatherRepository(result = successForecast()))

            val worker =
                launch(saveJob) {
                    useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")
                }
            worker.join()

            assertThat(worker.isCancelled).isTrue()
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `cancellation during the forecast rolls back the placeholder alert`() =
        runBlocking {
            val useCase = SaveAlertUseCase(alertDao, FakeWeatherRepository(error = CancellationException("gone")))

            val result = runCatching { useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "") }

            assertThat(result.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `cancellation swallowed by a provider still rolls back and rethrows`() =
        runBlocking {
            val saveJob = Job()
            val swallowingRepository =
                object : WeatherRepository {
                    override suspend fun getDailyForecast(
                        alertId: Long,
                        cityId: Long,
                        latitude: Double,
                        longitude: Double,
                        skipCache: Boolean,
                    ): ApiResult<AppForecastData, Unit> {
                        // Open-Meteo used to wrap the request in runCatching, turning cancellation
                        // into a failure result instead of propagating it.
                        saveJob.cancel()
                        return ApiResult.unknownFailure(CancellationException("swallowed"))
                    }

                    override suspend fun getForecastForService(
                        weatherForecastService: WeatherForecastService,
                        latitude: Double,
                        longitude: Double,
                    ): ApiResult<AppForecastData, Unit> = error("Not used")

                    override suspend fun isValidApiKey(
                        weatherForecastService: WeatherForecastService,
                        apiKey: String,
                    ): ApiResult<Boolean, String> = error("Not used")
                }
            val useCase = SaveAlertUseCase(alertDao, swallowingRepository)

            var returnedOutcome: SaveAlertUseCase.Outcome? = null
            val worker =
                launch(saveJob) {
                    returnedOutcome = useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")
                }
            worker.join()

            assertThat(worker.isCancelled).isTrue()
            // Must rethrow cancellation instead of reporting a forecast failure.
            assertThat(returnedOutcome).isNull()
            assertThat(alertDao.getAll()).isEmpty()
        }

    @Test
    fun `rollback failure does not throw or mask the forecast failure`() =
        runBlocking {
            val failingDao = ToggleableAlertDao(alertDao).apply { failDelete = true }
            val useCase = SaveAlertUseCase(failingDao, FakeWeatherRepository(result = ApiResult.apiFailure()))

            val outcome = useCase.save(city, WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")

            assertThat((outcome as SaveAlertUseCase.Outcome.ForecastFailure).failure)
                .isInstanceOf(ApiResult.Failure.ApiFailure::class.java)
        }

    private fun insertCity(): City =
        runBlocking {
            val newCity =
                City(
                    city = "Testville",
                    cityName = "Testville",
                    lat = 43.6532,
                    lng = -79.3832,
                    country = "Canada",
                    iso2 = "CA",
                    iso3 = "CAN",
                    provStateName = "Ontario",
                    capital = null,
                    population = 100_000,
                    id = nextCityId++,
                )
            database.cityDao().insertCity(newCity)
            newCity
        }

    private fun successForecast(): ApiResult<AppForecastData, Unit> = ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))
}

private class FakeWeatherRepository(
    private val result: ApiResult<AppForecastData, Unit>? = null,
    private val error: Exception? = null,
) : WeatherRepository {
    override suspend fun getDailyForecast(
        alertId: Long,
        cityId: Long,
        latitude: Double,
        longitude: Double,
        skipCache: Boolean,
    ): ApiResult<AppForecastData, Unit> {
        error?.let { throw it }
        return requireNotNull(result)
    }

    override suspend fun getForecastForService(
        weatherForecastService: WeatherForecastService,
        latitude: Double,
        longitude: Double,
    ): ApiResult<AppForecastData, Unit> = error("Not used")

    override suspend fun isValidApiKey(
        weatherForecastService: WeatherForecastService,
        apiKey: String,
    ): ApiResult<Boolean, String> = error("Not used")
}

private class ToggleableAlertDao(
    private val delegate: AlertDao,
) : AlertDao by delegate {
    var failInsert = false
    var failDelete = false

    override suspend fun insertAlert(alert: Alert): Long {
        if (failInsert) throw IllegalStateException("insert failed")
        return delegate.insertAlert(alert)
    }

    override suspend fun deleteAlertById(alertId: Long) {
        if (failDelete) throw IllegalStateException("delete failed")
        delegate.deleteAlertById(alertId)
    }
}
