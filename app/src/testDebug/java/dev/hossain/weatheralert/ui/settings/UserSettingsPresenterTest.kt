package dev.hossain.weatheralert.ui.settings

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.data.ApiKeyProviderImpl
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.addapikey.BringYourOwnApiKeyScreen
import dev.hossain.weatheralert.ui.compare.CompareProvidersScreen
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.work.WEATHER_CHECKER_WORKER_ID
import dev.hossain.weatheralert.work.observeWeatherUpdateIntervalForScheduling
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UserSettingsPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var apiKeyProvider: ApiKeyProviderImpl
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics
    private lateinit var state: UserSettingsScreen.State

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") },
            )
        preferencesManager = PreferencesManager(dataStore)
        apiKeyProvider = ApiKeyProviderImpl(preferencesManager)
        navigator = RecordingNavigator()
        analytics = RecordingAnalytics()
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    @Test
    fun `selecting a service persists the preference and updates state`() {
        present()
        awaitState { it.selectedService == WeatherForecastService.WEATHER_API }

        composeRule.runOnIdle {
            state.eventSink(UserSettingsScreen.Event.ServiceSelected(WeatherForecastService.TOMORROW_IO))
        }
        awaitState { it.selectedService == WeatherForecastService.TOMORROW_IO }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { preferencesManager.preferredWeatherForecastService.first() } ==
                WeatherForecastService.TOMORROW_IO
        }

        assertThat(runBlocking { preferencesManager.preferredWeatherForecastService.first() })
            .isEqualTo(WeatherForecastService.TOMORROW_IO)
    }

    @Test
    fun `selecting an update frequency persists it and updates the scheduled work`() {
        // Seed a saved interval and start the same preference-driven scheduler the app uses.
        runBlocking { preferencesManager.savePreferredUpdateInterval(12L) }
        dataStoreScope.observeWeatherUpdateIntervalForScheduling(context, preferencesManager)
        awaitScheduledInterval(TimeUnit.HOURS.toMillis(12))
        present()
        awaitState { it.selectedUpdateFrequency == 12L }

        composeRule.runOnIdle {
            state.eventSink(UserSettingsScreen.Event.UpdateFrequencySelected(6L))
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { preferencesManager.preferredUpdateInterval.first() } == 6L
        }
        awaitState { it.selectedUpdateFrequency == 6L }

        assertThat(runBlocking { preferencesManager.preferredUpdateInterval.first() }).isEqualTo(6L)
        awaitScheduledInterval(TimeUnit.HOURS.toMillis(6))
    }

    @Test
    fun `add service api key opens the key screen for the selected service`() {
        present()
        awaitState { it.selectedService == WeatherForecastService.WEATHER_API }

        composeRule.runOnIdle { state.eventSink(UserSettingsScreen.Event.AddServiceApiKey) }

        assertThat(navigator.goToCalls)
            .containsExactly(BringYourOwnApiKeyScreen(weatherApiService = WeatherForecastService.WEATHER_API))
    }

    @Test
    fun `removing the user key clears it from preferences`() {
        runBlocking {
            preferencesManager.savePreferredWeatherService(WeatherForecastService.WEATHER_API)
            preferencesManager.saveUserApiKey(WeatherForecastService.WEATHER_API, "userKey")
        }
        present()
        awaitState { it.isUserProvidedApiKeyInUse }

        composeRule.runOnIdle {
            state.eventSink(UserSettingsScreen.Event.RemoveServiceApiKey(WeatherForecastService.WEATHER_API))
        }
        awaitState { !it.isUserProvidedApiKeyInUse }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { preferencesManager.userApiKey(WeatherForecastService.WEATHER_API).first() } == null
        }

        assertThat(runBlocking { preferencesManager.userApiKey(WeatherForecastService.WEATHER_API).first() }).isNull()
    }

    @Test
    fun `compare providers opens the comparison screen`() {
        present()

        composeRule.runOnIdle { state.eventSink(UserSettingsScreen.Event.CompareProviders) }

        assertThat(navigator.goToCalls).containsExactly(CompareProvidersScreen())
    }

    @Test
    fun `go back pops the screen`() {
        present()

        composeRule.runOnIdle { state.eventSink(UserSettingsScreen.Event.GoBack) }

        assertThat(navigator.popCalls).hasSize(1)
    }

    private fun present() {
        val presenter =
            UserSettingsPresenter(
                navigator = navigator,
                preferencesManager = preferencesManager,
                apiKeyProvider = apiKeyProvider,
                analytics = analytics,
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()
    }

    private fun awaitState(predicate: (UserSettingsScreen.State) -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) { predicate(state) }
    }

    private fun awaitScheduledInterval(expectedMillis: Long) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val scheduledWork =
                WorkManager
                    .getInstance(context)
                    .getWorkInfosForUniqueWork(WEATHER_CHECKER_WORKER_ID)
                    .get()
            scheduledWork.singleOrNull()?.periodicityInfo?.repeatIntervalMillis == expectedMillis
        }
    }
}
