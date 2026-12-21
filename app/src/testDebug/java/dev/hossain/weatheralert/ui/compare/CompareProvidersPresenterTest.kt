package dev.hossain.weatheralert.ui.compare

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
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
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.addapikey.BringYourOwnApiKeyScreen
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CompareProvidersPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: AppDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics
    private lateinit var state: CompareProvidersScreen.State

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(context.cacheDir, "compare-${System.nanoTime()}.preferences_pb") },
            )
        preferencesManager = PreferencesManager(dataStore)
        navigator = RecordingNavigator()
        analytics = RecordingAnalytics()
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        database.close()
    }

    @Test
    fun `pre-filled city auto-fetches all enabled providers and keeps partial failures isolated`() {
        val enabled = WeatherForecastService.entries.filter { it.isEnabled }
        val openWeatherData =
            AppForecastData(
                latitude = 43.65,
                longitude = -79.38,
                snow = Snow(dailyCumulativeSnow = 5.0, nextDaySnow = 2.0, weeklyCumulativeSnow = 0.0),
                rain = Rain(dailyCumulativeRain = 0.0, nextDayRain = 0.0, weeklyCumulativeRain = 0.0),
                hourlyPrecipitation = emptyList(),
            )
        val repository =
            FakeCompareWeatherRepository { service, _, _ ->
                when (service) {
                    WeatherForecastService.TOMORROW_IO -> ApiResult.httpFailure(429)
                    WeatherForecastService.OPEN_WEATHER_MAP -> ApiResult.success(openWeatherData)
                    else -> ApiResult.success(AppForecastData(latitude = 43.65, longitude = -79.38, hourlyPrecipitation = emptyList()))
                }
            }

        present(
            screen =
                CompareProvidersScreen(
                    cityId = 1L,
                    cityName = "Toronto, Ontario, Canada",
                    latitude = 43.65,
                    longitude = -79.38,
                ),
            repository = repository,
        )

        awaitState { current ->
            !current.isComparing &&
                enabled.all { service ->
                    val res = current.providerResults[service]
                    res != null && res !is CompareProvidersScreen.ProviderForecastResult.Loading
                }
        }

        val owResult = state.providerResults[WeatherForecastService.OPEN_WEATHER_MAP]
        assertThat(owResult).isInstanceOf(CompareProvidersScreen.ProviderForecastResult.Success::class.java)
        assertThat((owResult as CompareProvidersScreen.ProviderForecastResult.Success).forecast.snow.dailyCumulativeSnow)
            .isEqualTo(5.0)

        val tomorrowResult = state.providerResults[WeatherForecastService.TOMORROW_IO]
        assertThat(tomorrowResult).isInstanceOf(CompareProvidersScreen.ProviderForecastResult.Error::class.java)
        assertThat((tomorrowResult as CompareProvidersScreen.ProviderForecastResult.Error).canAddApiKey).isTrue()
        assertThat(tomorrowResult.message).contains("Rate limit")
        assertThat(analytics.screenViews).contains(CompareProvidersScreen::class)
    }

    @Test
    fun `selecting a saved city loads forecasts for that city`() {
        val toronto = seedCityAndAlert()
        val repository =
            FakeCompareWeatherRepository { _, lat, lng ->
                ApiResult.success(AppForecastData(latitude = lat, longitude = lng, hourlyPrecipitation = emptyList()))
            }

        present(screen = CompareProvidersScreen(), repository = repository)
        awaitState { it.savedCities.any { city -> city.id == toronto.id } }

        send(CompareProvidersScreen.Event.CitySelected(toronto))
        awaitState {
            !it.isComparing &&
                it.selectedCityName == "Toronto, Ontario, Canada" &&
                it.providerResults.values.all { res -> res is CompareProvidersScreen.ProviderForecastResult.Success }
        }
    }

    @Test
    fun `use provider persists the preference and updates active state`() {
        present(
            screen = CompareProvidersScreen(),
            repository = FakeCompareWeatherRepository { _, _, _ -> ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList())) },
        )

        send(CompareProvidersScreen.Event.UseProvider(WeatherForecastService.OPEN_METEO))
        awaitState {
            it.activeService == WeatherForecastService.OPEN_METEO &&
                it.snackbarData?.message == "Switched provider to Open-Meteo."
        }

        assertThat(runBlocking { preferencesManager.preferredWeatherForecastService.first() })
            .isEqualTo(WeatherForecastService.OPEN_METEO)
    }

    @Test
    fun `add api key navigates to BringYourOwnApiKeyScreen with error origin`() {
        present(
            screen = CompareProvidersScreen(),
            repository = FakeCompareWeatherRepository { _, _, _ -> ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList())) },
        )

        send(CompareProvidersScreen.Event.AddApiKey(WeatherForecastService.WEATHER_API))

        assertThat(navigator.goToCalls)
            .containsExactly(
                BringYourOwnApiKeyScreen(
                    weatherApiService = WeatherForecastService.WEATHER_API,
                    isOriginatedFromError = true,
                ),
            )
    }

    @Test
    fun `stale retry result is discarded after clearing selected city`() {
        val retryDeferred = CompletableDeferred<ApiResult<AppForecastData, Unit>>()
        var attempt = 0
        val repository =
            FakeCompareWeatherRepository { service, _, _ ->
                if (service == WeatherForecastService.OPEN_WEATHER_MAP) {
                    attempt++
                    if (attempt == 1) {
                        ApiResult.httpFailure(500)
                    } else {
                        retryDeferred.await()
                    }
                } else {
                    ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))
                }
            }

        present(
            screen =
                CompareProvidersScreen(
                    cityId = 1L,
                    cityName = "Toronto, Ontario, Canada",
                    latitude = 43.65,
                    longitude = -79.38,
                ),
            repository = repository,
        )
        awaitState {
            !it.isComparing &&
                it.providerResults[WeatherForecastService.OPEN_WEATHER_MAP] is CompareProvidersScreen.ProviderForecastResult.Error
        }

        send(CompareProvidersScreen.Event.RetryProvider(WeatherForecastService.OPEN_WEATHER_MAP))
        awaitState {
            it.providerResults[WeatherForecastService.OPEN_WEATHER_MAP] is CompareProvidersScreen.ProviderForecastResult.Loading
        }

        send(CompareProvidersScreen.Event.ClearSelectedCity)
        awaitState { it.selectedCityName == null && it.providerResults.isEmpty() }

        retryDeferred.complete(ApiResult.success(AppForecastData(latitude = 43.65, longitude = -79.38, hourlyPrecipitation = emptyList())))
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        assertThat(state.providerResults).isEmpty()
    }

    @Test
    fun `cancelling a previous comparison does not clear loading state of the new comparison`() {
        val firstRunGate = CompletableDeferred<Unit>()
        val secondRunDeferred = CompletableDeferred<ApiResult<AppForecastData, Unit>>()
        var callCount = 0
        val repository =
            FakeCompareWeatherRepository { service, _, _ ->
                if (service == WeatherForecastService.OPEN_WEATHER_MAP) {
                    val currentCall = ++callCount
                    if (currentCall == 1) {
                        try {
                            firstRunGate.await()
                        } finally {
                            // Wait briefly during cancellation path to simulate an old job finishing after restart.
                        }
                        ApiResult.success(AppForecastData(latitude = 1.0, longitude = 1.0, hourlyPrecipitation = emptyList()))
                    } else {
                        secondRunDeferred.await()
                    }
                } else {
                    ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))
                }
            }

        present(
            screen =
                CompareProvidersScreen(
                    cityId = 1L,
                    cityName = "Toronto, Ontario, Canada",
                    latitude = 43.65,
                    longitude = -79.38,
                ),
            repository = repository,
        )
        awaitState { it.isComparing }

        send(CompareProvidersScreen.Event.Refresh)
        firstRunGate.complete(Unit)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        assertThat(state.isComparing).isTrue()

        secondRunDeferred.complete(
            ApiResult.success(AppForecastData(latitude = 43.65, longitude = -79.38, hourlyPrecipitation = emptyList())),
        )
        awaitState { !it.isComparing }
    }

    @Test
    fun `go back pops navigator`() {
        present(
            screen = CompareProvidersScreen(),
            repository = FakeCompareWeatherRepository { _, _, _ -> ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList())) },
        )

        send(CompareProvidersScreen.Event.GoBack)

        assertThat(navigator.popCalls).hasSize(1)
    }

    private fun seedCityAndAlert(): City =
        runBlocking {
            val city =
                City(
                    id = 1L,
                    city = "Toronto",
                    cityName = "Toronto",
                    lat = 43.65,
                    lng = -79.38,
                    country = "Canada",
                    iso2 = "CA",
                    iso3 = "CAN",
                    provStateName = "Ontario",
                    capital = "admin",
                    population = 2_930_000,
                )
            database.cityDao().insertCity(city)
            database.alertDao().insertAlert(
                Alert(
                    cityId = city.id,
                    alertCategory = WeatherAlertCategory.SNOW_FALL,
                    threshold = 10f,
                    notes = "",
                ),
            )
            city
        }

    private fun present(
        screen: CompareProvidersScreen,
        repository: WeatherRepository,
    ) {
        val presenter =
            CompareProvidersPresenter(
                navigator = navigator,
                screen = screen,
                weatherRepository = repository,
                preferencesManager = preferencesManager,
                alertDao = database.alertDao(),
                cityDao = database.cityDao(),
                analytics = analytics,
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()
    }

    private fun send(event: CompareProvidersScreen.Event) {
        composeRule.runOnIdle { state.eventSink(event) }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun awaitState(predicate: (CompareProvidersScreen.State) -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) { predicate(state) }
    }

    private class FakeCompareWeatherRepository(
        private val responder: suspend (WeatherForecastService, Double, Double) -> ApiResult<AppForecastData, Unit>,
    ) : WeatherRepository {
        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> = throw AssertionError("getDailyForecast should not be called on compare screen")

        override suspend fun getForecastForService(
            weatherForecastService: WeatherForecastService,
            latitude: Double,
            longitude: Double,
        ): ApiResult<AppForecastData, Unit> = responder(weatherForecastService, latitude, longitude)

        override suspend fun isValidApiKey(
            weatherForecastService: WeatherForecastService,
            apiKey: String,
        ): ApiResult<Boolean, String> = throw AssertionError("isValidApiKey should not be called")
    }
}
