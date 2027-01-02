package dev.hossain.weatheralert.data

import android.content.Context
import androidx.room.Room.inMemoryDatabaseBuilder
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.openmeteo.api.OpenMeteoService
import com.openmeteo.api.model.OpenMeteoForecastResponse
import com.slack.eithernet.ApiResult
import com.visualcrossing.api.di.VisualCrossingModule
import com.weatherapi.api.di.WeatherApiModule
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.Rain
import dev.hossain.weatheralert.datamodel.Snow
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityDao
import dev.hossain.weatheralert.db.CityForecast
import dev.hossain.weatheralert.db.CityForecastDao
import dev.hossain.weatheralert.di.RepositoryTestGraph
import dev.hossain.weatheralert.test.TestUtils
import dev.hossain.weatheralert.util.ClockProvider
import dev.zacsweers.metro.createGraphFactory
import io.tomorrow.api.di.TomorrowIoModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.openweathermap.api.di.OpenWeatherModule
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Tests [WeatherRepository] using [MockWebServer].
 */
@RunWith(RobolectricTestRunner::class)
class WeatherRepositoryTest {
    // Guide @ https://github.com/square/okhttp/tree/master/mockwebserver
    private lateinit var mockWebServer: MockWebServer

    private lateinit var weatherRepository: WeatherRepository
    private val context: Context = ApplicationProvider.getApplicationContext()

    private lateinit var appDatabase: AppDatabase
    private lateinit var cityForecastDao: CityForecastDao
    private lateinit var alertDao: AlertDao
    private lateinit var cityDao: CityDao

    private lateinit var preferencesManager: PreferencesManager
    private lateinit var graph: RepositoryTestGraph

    @Before
    fun setUp() =
        runTest {
            mockWebServer = MockWebServer()
            mockWebServer.start()
            OpenWeatherModule.openWeatherBaseUrl = mockWebServer.url("/")
            TomorrowIoModule.tomorrowIoBaseUrl = mockWebServer.url("/")
            WeatherApiModule.weatherApiBaseUrl = mockWebServer.url("/")
            VisualCrossingModule.visualCrossingBaseUrl = mockWebServer.url("/")

            setUpDatabaseWithData()

            // Production Metro wiring (services, API keys, preferences) against a fake server.
            graph = createGraphFactory<RepositoryTestGraph.Factory>().create(context)
            preferencesManager = graph.preferencesManager

            // This test loads mock data responses using OpenWeatherMap service.
            preferencesManager.savePreferredWeatherService(WeatherForecastService.OPEN_WEATHER_MAP)

            weatherRepository = buildRepository()
        }

    private fun buildRepository(openMeteoService: OpenMeteoService = graph.openMeteoService): WeatherRepository =
        WeatherRepositoryImpl(
            apiKeyProvider = graph.apiKeyProvider,
            openWeatherService = graph.openWeatherService,
            tomorrowIoService = graph.tomorrowIoService,
            openMeteoService = openMeteoService,
            weatherApiService = graph.weatherApiService,
            visualCrossingService = graph.visualCrossingService,
            cityForecastDao = cityForecastDao,
            timeUtil = graph.timeUtil,
            activeWeatherService = graph.activeWeatherService,
            clockProvider =
                object : ClockProvider {
                    override fun getClock(): Clock = Clock.fixed(Instant.parse("2025-01-05T00:00:00Z"), ZoneId.systemDefault())
                },
        )

    private fun setUpDatabaseWithData() {
        appDatabase =
            inMemoryDatabaseBuilder(
                context = context,
                klass = AppDatabase::class.java,
            ).allowMainThreadQueries()
                .build()
        cityForecastDao = appDatabase.forecastDao()
        alertDao = appDatabase.alertDao()
        cityDao = appDatabase.cityDao()

        prepopulateCityAndAlertData()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
        appDatabase.close()
    }

    @Test
    fun testGetDailyForecast() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "lat": 43.9319,
                          "lon": -78.851,
                          "timezone": "America/Toronto",
                          "timezone_offset": -18000,
                          "daily": []
                        }
                        """.trimIndent(),
                    ),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast = (result as ApiResult.Success).value
            assertThat(forecast.snow.dailyCumulativeSnow).isEqualTo(0.0)
        }

    @Test
    fun `given weather response for chicago - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-chicago.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(33.44)
            assertThat(forecast.longitude).isEqualTo(-94.04)
        }

    @Test
    fun `given weather response for cancun - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-cancun.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(21.1619)
            assertThat(forecast.longitude).isEqualTo(-86.8515)
        }

    @Test
    fun `given weather response for toronto - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-toronto-warning.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(43.7)
            assertThat(forecast.longitude).isEqualTo(-79.42)
        }

    @Test
    fun `given weather response for oshawa with hourly data - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-hourly-snow-oshawa.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(43.9319)
            assertThat(forecast.longitude).isEqualTo(-78.851)
        }

    @Test
    fun `given weather response for kansas - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-kansas-snowing.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(38.4685)
            assertThat(forecast.longitude).isEqualTo(-100.9596)
            assertThat(forecast.snow.dailyCumulativeSnow).isWithin(0.001).of(1.1)
        }

    @Test
    fun `given weather response for St Louis Missouri - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-st-louis-missouri-heavy-snow.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(38.6289)
            assertThat(forecast.longitude).isEqualTo(-90.2546)
            assertThat(forecast.snow.dailyCumulativeSnow).isWithin(0.001).of(27.13)
        }

    @Test
    fun `given weather response for yazoo city mississippi - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(TestUtils.loadJsonFromResources("open-weather-yazoo-city-mississippi-raining.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(32.864)
            assertThat(forecast.longitude).isEqualTo(-90.43)
            assertThat(forecast.rain.dailyCumulativeRain).isWithin(0.001).of(8.85)
        }

    @Test
    fun `given weatherapi response for oshawa with lots of snow - provides success response with parsed data`() =
        runTest {
            preferencesManager.savePreferredWeatherService(WeatherForecastService.WEATHER_API)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("weatherapi-oshawa-2025-02-12-lots-of-snow.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(43.9)
            assertThat(forecast.longitude).isEqualTo(-78.867)
            // The fixture's first day is 4.66 mm of rain; the 24.43 cm of snow falls on the
            // second day, outside the next-24h and next-local-day windows for this fixed clock.
            assertThat(forecast.snow.dailyCumulativeSnow).isEqualTo(0.0)
            assertThat(forecast.snow.nextDaySnow).isEqualTo(0.0)
            assertThat(forecast.rain.dailyCumulativeRain).isWithin(0.001).of(4.66)
            assertThat(forecast.rain.nextDayRain).isEqualTo(0.0)
        }

    @Test
    fun `given weather response for oshawa - provides success response with parsed data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-oshawa-snow-fall.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = -0.0,
                )
            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(43.9)
            assertThat(forecast.longitude).isEqualTo(-78.85)
            assertThat(forecast.snow.dailyCumulativeSnow).isWithin(0.001).of(5.89)
            assertThat(forecast.snow.nextDaySnow).isEqualTo(0.0)
            assertThat(forecast.rain.dailyCumulativeRain).isEqualTo(0.0)
            assertThat(forecast.rain.nextDayRain).isEqualTo(0.0)
        }

    @Test
    fun `given a fresh cached forecast - does not hit the network again`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-chicago.json")),
            )

            val fetched =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                    skipCache = true,
                )
            assertThat(fetched).isInstanceOf(ApiResult.Success::class.java)

            val cached =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                )

            assertThat(cached).isInstanceOf(ApiResult.Success::class.java)
            assertThat((cached as ApiResult.Success).value.snow.dailyCumulativeSnow)
                .isEqualTo((fetched as ApiResult.Success).value.snow.dailyCumulativeSnow)
            assertThat(mockWebServer.requestCount).isEqualTo(1)
        }

    @Test
    fun `skipCache requests fresh data every time`() =
        runTest {
            repeat(2) {
                mockWebServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(loadJsonFromResources("open-weather-chicago.json")),
                )
            }

            repeat(2) {
                val result =
                    weatherRepository.getDailyForecast(
                        alertId = 1,
                        cityId = 1,
                        latitude = 0.0,
                        longitude = 0.0,
                        skipCache = true,
                    )
                assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            }

            assertThat(mockWebServer.requestCount).isEqualTo(2)
        }

    @Test
    fun `open meteo cancellation is propagated instead of turned into a failure`() =
        runTest {
            preferencesManager.savePreferredWeatherService(WeatherForecastService.OPEN_METEO)
            val cancellingOpenMeteoService =
                object : OpenMeteoService {
                    override suspend fun getWeatherForecast(
                        latitude: Float,
                        longitude: Float,
                        clock: Clock,
                    ): OpenMeteoForecastResponse = throw CancellationException("cancelled")
                }
            val repository = buildRepository(openMeteoService = cancellingOpenMeteoService)

            val result =
                runCatching {
                    repository.getDailyForecast(
                        alertId = 1,
                        cityId = 1,
                        latitude = 0.0,
                        longitude = 0.0,
                        skipCache = true,
                    )
                }

            // Previously runCatching converted this into ApiResult.unknownFailure(...)
            assertThat(result.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
        }

    @Test
    fun `switching provider affects alerts that already have a cached forecast`() =
        runTest {
            // Cache a forecast with the OpenWeather provider.
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-chicago.json")),
            )
            val cached =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                    skipCache = true,
                )
            assertThat(cached).isInstanceOf(ApiResult.Success::class.java)

            // The user switches provider in Settings.
            preferencesManager.savePreferredWeatherService(WeatherForecastService.WEATHER_API)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("weatherapi-oshawa-2025-02-12-lots-of-snow.json")),
            )

            val switched =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                    skipCache = true,
                )

            // Previously the cached forecast's provider won and OpenWeather was called again.
            assertThat(switched).isInstanceOf(ApiResult.Success::class.java)
            mockWebServer.takeRequest() // OpenWeather
            val switchedRequest = mockWebServer.takeRequest()
            assertThat(switchedRequest.path).contains("forecast.json")
        }

    @Test
    fun `weather api uses the user provided key`() =
        runTest {
            val userKey = "0123456789abcdef0123456789abcdef"
            preferencesManager.saveUserApiKey(WeatherForecastService.WEATHER_API, userKey)
            preferencesManager.savePreferredWeatherService(WeatherForecastService.WEATHER_API)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("weatherapi-oshawa-2025-02-12-lots-of-snow.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                    skipCache = true,
                )

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            // Previously BuildConfig.WEATHERAPI_API_KEY was always used.
            assertThat(mockWebServer.takeRequest().requestUrl?.queryParameter("key")).isEqualTo(userKey)
        }

    @Test
    fun `provider http failure is surfaced as HttpFailure`() =
        runTest {
            mockWebServer.enqueue(MockResponse().setResponseCode(500))

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                    skipCache = true,
                )

            assertThat(result).isInstanceOf(ApiResult.Failure.HttpFailure::class.java)
        }

    @Test
    fun `given tomorrow io response - provides success response with parsed data`() =
        runTest {
            preferencesManager.savePreferredWeatherService(WeatherForecastService.TOMORROW_IO)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("tomorrow-io-boston-forecast-2025-01-10.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 42.3478,
                    longitude = -71.0466,
                    skipCache = true,
                )

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val forecast: AppForecastData = (result as ApiResult.Success).value
            assertThat(forecast.latitude).isEqualTo(42.3478)
            assertThat(forecast.longitude).isEqualTo(-71.0466)
        }

    @Test
    fun `open meteo success is cached and reused for fresh requests`() =
        runTest {
            preferencesManager.savePreferredWeatherService(WeatherForecastService.OPEN_METEO)
            val fakeOpenMeteo =
                FakeOpenMeteoService {
                    OpenMeteoForecastResponse(
                        AppForecastData(
                            latitude = 43.65,
                            longitude = -79.38,
                            snow = Snow(dailyCumulativeSnow = 4.0),
                            rain = Rain(dailyCumulativeRain = 1.0),
                            hourlyPrecipitation = emptyList(),
                        ),
                    )
                }
            val repository = buildRepository(openMeteoService = fakeOpenMeteo)

            val fresh =
                repository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 43.65,
                    longitude = -79.38,
                    skipCache = true,
                )
            val cached =
                repository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 43.65,
                    longitude = -79.38,
                    skipCache = false,
                )

            assertThat(fresh).isInstanceOf(ApiResult.Success::class.java)
            assertThat((fresh as ApiResult.Success).value.snow.dailyCumulativeSnow).isEqualTo(4.0)
            assertThat(cached).isInstanceOf(ApiResult.Success::class.java)
            assertThat((cached as ApiResult.Success).value.rain.dailyCumulativeRain).isEqualTo(1.0)
            assertThat(fakeOpenMeteo.calls).isEqualTo(1)
        }

    @Test
    fun `open meteo exception is mapped to UnknownFailure`() =
        runTest {
            preferencesManager.savePreferredWeatherService(WeatherForecastService.OPEN_METEO)
            val failingOpenMeteo = FakeOpenMeteoService { throw IllegalStateException("open meteo down") }

            val result =
                buildRepository(openMeteoService = failingOpenMeteo).getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 43.65,
                    longitude = -79.38,
                    skipCache = true,
                )

            assertThat(result).isInstanceOf(ApiResult.Failure.UnknownFailure::class.java)
        }

    @Test
    fun `a cached forecast older than 24 hours triggers a network refresh`() =
        runTest {
            preferencesManager.savePreferredWeatherService(WeatherForecastService.OPEN_WEATHER_MAP)
            cityForecastDao.insertCityForecast(
                CityForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                    dailyCumulativeSnow = 0.0,
                    nextDaySnow = 0.0,
                    dailyCumulativeRain = 0.0,
                    nextDayRain = 0.0,
                    forecastSourceService = WeatherForecastService.OPEN_WEATHER_MAP,
                    createdAt = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2),
                    hourlyPrecipitation = emptyList(),
                ),
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-chicago.json")),
            )

            val result =
                weatherRepository.getDailyForecast(
                    alertId = 1,
                    cityId = 1,
                    latitude = 0.0,
                    longitude = 0.0,
                    skipCache = false,
                )

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            assertThat((result as ApiResult.Success).value.latitude).isEqualTo(33.44)
            assertThat(mockWebServer.requestCount).isEqualTo(1)
        }

    @Test
    fun `validating an open weather api key returns true on success`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("open-weather-overview-new-york.json")),
            )

            val result = weatherRepository.isValidApiKey(WeatherForecastService.OPEN_WEATHER_MAP, "key")

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            assertThat((result as ApiResult.Success).value).isEqualTo(true)
        }

    @Test
    fun `validating an open weather api key maps http failure`() =
        runTest {
            mockWebServer.enqueue(MockResponse().setResponseCode(401))

            val result = weatherRepository.isValidApiKey(WeatherForecastService.OPEN_WEATHER_MAP, "bad-key")

            assertThat(result).isInstanceOf(ApiResult.Failure.HttpFailure::class.java)
            assertThat((result as ApiResult.Failure.HttpFailure).code).isEqualTo(401)
        }

    @Test
    fun `validating a tomorrow io api key returns true on success`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("tomorrow-io-realtime-data-toronto.json")),
            )

            val result = weatherRepository.isValidApiKey(WeatherForecastService.TOMORROW_IO, "key")

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            assertThat((result as ApiResult.Success).value).isEqualTo(true)
        }

    @Test
    fun `validating a tomorrow io api key maps http failure`() =
        runTest {
            mockWebServer.enqueue(MockResponse().setResponseCode(403))

            val result = weatherRepository.isValidApiKey(WeatherForecastService.TOMORROW_IO, "bad-key")

            assertThat(result).isInstanceOf(ApiResult.Failure.HttpFailure::class.java)
            assertThat((result as ApiResult.Failure.HttpFailure).code).isEqualTo(403)
        }

    @Test
    fun `validating a weather api key returns true on success`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(loadJsonFromResources("weatherapi-oshawa-2025-02-12-lots-of-snow.json")),
            )

            val result = weatherRepository.isValidApiKey(WeatherForecastService.WEATHER_API, "key")

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            assertThat((result as ApiResult.Success).value).isEqualTo(true)
        }

    @Test
    fun `validating a weather api key maps http failure`() =
        runTest {
            mockWebServer.enqueue(MockResponse().setResponseCode(401))

            val result = weatherRepository.isValidApiKey(WeatherForecastService.WEATHER_API, "bad-key")

            assertThat(result).isInstanceOf(ApiResult.Failure.HttpFailure::class.java)
            assertThat((result as ApiResult.Failure.HttpFailure).code).isEqualTo(401)
        }

    @Test
    fun `validating an open meteo api key reports no key needed`() =
        runTest {
            val result = runCatching { weatherRepository.isValidApiKey(WeatherForecastService.OPEN_METEO, "any") }

            assertThat(result.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        }

    @Test
    fun `getForecastForService fetches open meteo forecast without caching to database`() =
        runTest {
            val expectedForecast =
                AppForecastData(
                    latitude = 43.65,
                    longitude = -79.38,
                    snow = Snow(dailyCumulativeSnow = 12.0, nextDaySnow = 4.0, weeklyCumulativeSnow = 0.0),
                    rain = Rain(dailyCumulativeRain = 1.5, nextDayRain = 0.0, weeklyCumulativeRain = 0.0),
                    hourlyPrecipitation = emptyList(),
                )
            val fakeOpenMeteo = FakeOpenMeteoService { OpenMeteoForecastResponse(appForecastData = expectedForecast) }
            val repository = buildRepository(openMeteoService = fakeOpenMeteo)

            val result =
                repository.getForecastForService(
                    weatherForecastService = WeatherForecastService.OPEN_METEO,
                    latitude = 43.65,
                    longitude = -79.38,
                )

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            assertThat((result as ApiResult.Success).value).isEqualTo(expectedForecast)
            assertThat(fakeOpenMeteo.calls).isEqualTo(1)
            assertThat(cityForecastDao.getCityForecastByAlertIdAndCityId(alertId = 1L, cityId = 1L)).isNull()
        }

    @Test
    fun `Visual Crossing validation uses the submitted key and recognizes rejected credentials`() =
        runTest {
            val service = WeatherForecastService.VISUAL_CROSSING
            mockWebServer.enqueue(MockResponse().setBody("""{"latitude":40.72,"longitude":-73.98}"""))
            mockWebServer.enqueue(MockResponse().setResponseCode(401))

            val accepted = weatherRepository.isValidApiKey(service, "submitted-key") as ApiResult.Success
            val rejected = weatherRepository.isValidApiKey(service, "rejected-key") as ApiResult.Failure.HttpFailure
            assertThat(accepted.value).isTrue()
            assertThat(rejected.code).isEqualTo(401)

            val firstRequest = checkNotNull(mockWebServer.takeRequest(2, TimeUnit.SECONDS))
            assertThat(firstRequest.requestUrl?.queryParameter("key")).isEqualTo("submitted-key")
        }

    @Test
    fun `validation preserves network failures for every provider that requires a key`() =
        runTest {
            for (provider in providersWithKeys) {
                mockWebServer.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY).setBody("{}".repeat(50)))

                val result = weatherRepository.isValidApiKey(provider, "key")

                assertThat(result).isInstanceOf(ApiResult.Failure.NetworkFailure::class.java)
            }
        }

    @Test
    fun `validation preserves decoding failures for every provider that requires a key`() =
        runTest {
            for (provider in providersWithKeys) {
                mockWebServer.enqueue(MockResponse().setBody("{}"))

                val result = weatherRepository.isValidApiKey(provider, "key")

                assertThat(result).isInstanceOf(ApiResult.Failure.UnknownFailure::class.java)
            }
        }

    @Test
    fun `Visual Crossing forecast uses the stored key and caches successful data`() =
        runTest {
            val service = WeatherForecastService.VISUAL_CROSSING
            preferencesManager.savePreferredWeatherService(service)
            preferencesManager.saveUserApiKey(service, "visual-crossing-test-key")
            mockWebServer.enqueue(MockResponse().setBody("""{"latitude":43.65,"longitude":-79.38}"""))

            val result = weatherRepository.getDailyForecast(1L, 1L, 43.65, -79.38)

            assertThat((result as ApiResult.Success).value.latitude).isEqualTo(43.65)
            assertThat(cityForecastDao.getCityForecastByAlertIdAndCityId(1L, 1L)).isNotNull()
            val request = checkNotNull(mockWebServer.takeRequest(2, TimeUnit.SECONDS))
            assertThat(request.requestUrl?.queryParameter("key")).isEqualTo("visual-crossing-test-key")
        }

    @Test
    fun `forecast requests preserve provider HTTP failures and leave the cache empty`() =
        runTest {
            for (provider in providersWithKeys) {
                preferencesManager.savePreferredWeatherService(provider)
                mockWebServer.enqueue(MockResponse().setResponseCode(429))

                val result = weatherRepository.getDailyForecast(1L, 1L, 43.65, -79.38)

                assertThat(result).isInstanceOf(ApiResult.Failure.HttpFailure::class.java)
                assertThat((result as ApiResult.Failure.HttpFailure).code).isEqualTo(429)
                assertThat(cityForecastDao.getCityForecastByAlertIdAndCityId(1L, 1L)).isNull()
            }
        }

    private val providersWithKeys =
        listOf(
            WeatherForecastService.OPEN_WEATHER_MAP,
            WeatherForecastService.TOMORROW_IO,
            WeatherForecastService.WEATHER_API,
            WeatherForecastService.VISUAL_CROSSING,
        )

    // Helper method to load JSON from resources using shared utility
    private fun loadJsonFromResources(fileName: String): String = TestUtils.loadJsonFromResources(fileName)

    private fun prepopulateCityAndAlertData() {
        // Clear all tables before inserting test data to avoid foreign key constraint violations
        appDatabase.clearAllTables()

        cityDao.insertCitySync(
            City(
                id = 1,
                city = "Salt Lake City",
                cityName = "Salt Lake City",
                lat = 0.0,
                lng = 0.0,
                country = "US",
                iso2 = "US",
                iso3 = "USA",
                provStateName = "California",
                capital = "Sacramento",
                population = 1000000,
            ),
        )

        // Insert an alert first to satisfy the foreign key constraint
        val alertId =
            alertDao.insertAlertSync(
                Alert(
                    id = 1,
                    cityId = 1,
                    alertCategory = WeatherAlertCategory.SNOW_FALL,
                    threshold = 1.0f,
                    notes = "Test alert",
                ),
            )
        println("Inserted alert with ID: $alertId")
    }
}

private class FakeOpenMeteoService(
    private val response: () -> OpenMeteoForecastResponse,
) : OpenMeteoService {
    var calls = 0
        private set

    override suspend fun getWeatherForecast(
        latitude: Float,
        longitude: Float,
        clock: Clock,
    ): OpenMeteoForecastResponse {
        calls++
        return response()
    }
}
