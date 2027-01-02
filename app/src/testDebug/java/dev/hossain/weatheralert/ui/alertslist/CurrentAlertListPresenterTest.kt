package dev.hossain.weatheralert.ui.alertslist

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.data.BackgroundCheckFailure
import dev.hossain.weatheralert.data.BackgroundCheckFailureType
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
import dev.hossain.weatheralert.network.NetworkMonitor
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.about.AboutAppScreen
import dev.hossain.weatheralert.ui.about.AppCreditsScreen
import dev.hossain.weatheralert.ui.addalert.AddNewWeatherAlertScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import dev.hossain.weatheralert.ui.history.AlertHistoryScreen
import dev.hossain.weatheralert.ui.onboarding.OnboardingScreen
import dev.hossain.weatheralert.ui.settings.UserSettingsScreen
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CurrentAlertListPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var database: AppDatabase
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics
    private lateinit var uriHandler: RecordingUriHandler
    private lateinit var state: CurrentWeatherAlertScreen.State

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(context.cacheDir, "alerts-${System.nanoTime()}.preferences_pb") },
            )
        preferencesManager = PreferencesManager(dataStore)
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        navigator = RecordingNavigator()
        analytics = RecordingAnalytics()
        uriHandler = RecordingUriHandler()
    }

    @Test
    fun `menu events navigate and record feedback and tutorial analytics`() {
        present(ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))))
        awaitState { it.tiles != null }

        composeRule.runOnIdle {
            state.eventSink(CurrentWeatherAlertScreen.Event.OnItemClicked(42L))
            state.eventSink(CurrentWeatherAlertScreen.Event.AddNewAlertClicked)
            state.eventSink(CurrentWeatherAlertScreen.Event.SettingsClicked)
            state.eventSink(CurrentWeatherAlertScreen.Event.HistoryClicked)
            state.eventSink(CurrentWeatherAlertScreen.Event.AboutAppClicked)
            state.eventSink(CurrentWeatherAlertScreen.Event.CreditsClicked)
            state.eventSink(CurrentWeatherAlertScreen.Event.ViewOnboardingClicked)
            state.eventSink(CurrentWeatherAlertScreen.Event.SendFeedbackClicked)
            state.eventSink(CurrentWeatherAlertScreen.Event.LearnMoreClicked(isOpened = true))
            state.eventSink(CurrentWeatherAlertScreen.Event.LearnMoreClicked(isOpened = false))
        }

        assertThat(navigator.goToCalls)
            .containsExactly(
                WeatherAlertDetailsScreen(42L),
                AddNewWeatherAlertScreen,
                UserSettingsScreen,
                AlertHistoryScreen,
                AboutAppScreen,
                AppCreditsScreen,
                OnboardingScreen(),
            ).inOrder()
        assertThat(uriHandler.openedUris)
            .containsExactly("https://github.com/hossain-khan/android-weather-alert/issues")
        assertThat(analytics.sendFeedbackCount).isEqualTo(1)
        assertThat(analytics.tutorials).containsExactly(false, true).inOrder()
    }

    @Test
    fun `loads rain and snow tiles and marks active alerts`() {
        insertAlert(category = WeatherAlertCategory.RAIN_FALL, threshold = 5f, notes = "umbrella")
        insertAlert(category = WeatherAlertCategory.SNOW_FALL, threshold = 50f, notes = "boots")
        present(
            ScriptedRepository(
                ApiResult.success(
                    AppForecastData(
                        snow = Snow(dailyCumulativeSnow = 3.0),
                        rain = Rain(dailyCumulativeRain = 12.0),
                        hourlyPrecipitation = emptyList(),
                    ),
                ),
            ),
        )
        awaitState { it.tiles?.size == 2 }

        val rainTile = state.tiles!!.first { it.category == WeatherAlertCategory.RAIN_FALL }
        val snowTile = state.tiles!!.first { it.category == WeatherAlertCategory.SNOW_FALL }
        assertThat(rainTile.isAlertActive).isTrue()
        assertThat(rainTile.alertNote).isEqualTo("umbrella")
        assertThat(snowTile.isAlertActive).isFalse()
        assertThat(analytics.screenViews).contains(CurrentWeatherAlertScreen::class)
    }

    @Test
    fun `repository failure still renders the (empty) alert list`() {
        insertAlert(category = WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")
        present(ScriptedRepository(ApiResult.httpFailure(500)))
        awaitState { it.tiles != null }

        assertThat(state.tiles).isEmpty()
    }

    @Test
    fun `message events clear pending feedback state`() {
        insertAlert(category = WeatherAlertCategory.SNOW_FALL, threshold = 5f, notes = "")
        present(ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))))
        awaitState { it.tiles?.size == 1 }
        val tile = state.tiles!!.single()

        composeRule.runOnIdle {
            state.eventSink(CurrentWeatherAlertScreen.Event.AlertRemoved(tile))
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { state.recentlyDeletedAlert != null }
        send(CurrentWeatherAlertScreen.Event.MessageShown)
        awaitState { it.recentlyDeletedAlert == null }

        // Removing an alert that is not in the list produces an error message.
        val phantomUuid = "phantom-${System.nanoTime()}"
        val phantom = tile.copy(alertId = 999L, uuid = phantomUuid)
        send(CurrentWeatherAlertScreen.Event.AlertRemoved(phantom))
        awaitState { it.userMessage != null }
        send(CurrentWeatherAlertScreen.Event.UserMessageShown)
        awaitState { it.userMessage == null }
    }

    private fun send(event: CurrentWeatherAlertScreen.Event) {
        composeRule.runOnIdle { state.eventSink(event) }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun insertAlert(
        category: WeatherAlertCategory,
        threshold: Float,
        notes: String,
    ) {
        runBlocking {
            if (database.cityDao().getCityById(1L) == null) {
                database.cityDao().insertCity(
                    City(
                        city = "Toronto",
                        cityName = "Toronto",
                        lat = 43.6532,
                        lng = -79.3832,
                        country = "Canada",
                        iso2 = "CA",
                        iso3 = "CAN",
                        provStateName = "Ontario",
                        capital = null,
                        population = 1_000_000,
                        id = 1L,
                    ),
                )
            }
            database.alertDao().insertAlert(
                Alert(
                    cityId = 1L,
                    alertCategory = category,
                    threshold = threshold,
                    notes = notes,
                ),
            )
        }
    }

    @Test
    fun `failure banner dismiss clears stored failure and settings opens UserSettingsScreen`() =
        runTest {
            val failure =
                BackgroundCheckFailure(
                    type = BackgroundCheckFailureType.AUTH_OR_QUOTA,
                    serviceName = "Visual Crossing",
                    timestampMillis = 123456L,
                    httpCode = 401,
                )
            preferencesManager.saveLastBackgroundCheckFailure(failure)

            present(ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))))
            awaitState { it.lastBackgroundCheckFailure == failure }

            state.eventSink(CurrentWeatherAlertScreen.Event.OpenSettingsForFailure)
            assertThat(navigator.goToCalls).contains(UserSettingsScreen)

            state.eventSink(CurrentWeatherAlertScreen.Event.DismissFailureBanner)
            awaitState { it.lastBackgroundCheckFailure == null }
        }

    private fun present(repository: WeatherRepository) {
        val presenter =
            CurrentWeatherAlertPresenter(
                navigator = navigator,
                screen = CurrentWeatherAlertScreen("test"),
                weatherRepository = repository,
                alertDao = database.alertDao(),
                networkMonitor = NetworkMonitor(context),
                analytics = analytics,
                preferencesManager = preferencesManager,
            )
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                WeatherAlertAppTheme {
                    state = presenter.present()
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun awaitState(predicate: (CurrentWeatherAlertScreen.State) -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) { predicate(state) }
    }

    private class RecordingUriHandler : UriHandler {
        val openedUris = mutableListOf<String>()

        override fun openUri(uri: String) {
            openedUris += uri
        }
    }

    private class ScriptedRepository(
        private val result: ApiResult<AppForecastData, Unit>,
    ) : WeatherRepository {
        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> = result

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
}
