package dev.hossain.weatheralert.ui.addapikey

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.data.ApiKeyProvider
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.WeatherRepository
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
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

/**
 * Covers the BYO-key flow: async prefill must not overwrite user edits, and submitting a key
 * validates, persists, and navigates correctly for success and failure.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BringYourOwnApiKeyPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(context.cacheDir, "byo-${System.nanoTime()}.preferences_pb") },
            )
        preferencesManager = PreferencesManager(dataStore)
        navigator = RecordingNavigator()
        analytics = RecordingAnalytics()
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    @Test
    fun `user edits during slow prefill are not overwritten`() {
        val provider = DelayedApiKeyProvider()
        lateinit var state: BringYourOwnApiKeyScreen.State
        val presenter = presenter(provider, UnusedWeatherRepository)
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state.eventSink(BringYourOwnApiKeyScreen.Event.ApiKeyChanged("typed-by-user"))
        }
        provider.gate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000) { provider.hasUserProvidedCalled }
        composeRule.waitForIdle()
        advanceComposition()

        assertThat(state.apiKeyInput).isEqualTo("typed-by-user")
        assertThat(state.isUserProvidedApiKey).isFalse()
    }

    @Test
    fun `saved key is prefilled when the user has not edited`() {
        val provider = DelayedApiKeyProvider()
        lateinit var state: BringYourOwnApiKeyScreen.State
        val presenter = presenter(provider, UnusedWeatherRepository)
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        provider.gate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000) { state.apiKeyInput == "saved-key" }

        assertThat(state.isUserProvidedApiKey).isTrue()
    }

    @Test
    fun `submitting a valid key saves it and pops when originated from error`() {
        val repository = ScriptedWeatherRepository(ApiResult.success(true))
        lateinit var state: BringYourOwnApiKeyScreen.State
        val presenter = presenter(NoPrefillProvider, repository, isOriginatedFromError = true)
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state.eventSink(BringYourOwnApiKeyScreen.Event.ApiKeyChanged("new-key"))
            state.eventSink(BringYourOwnApiKeyScreen.Event.SubmitApiKey("new-key"))
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { preferencesManager.userApiKey(WeatherForecastService.OPEN_WEATHER_MAP).first() } == "new-key"
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            state.snackbarData?.message?.contains("valid") == true && !state.isApiCallInProgress
        }
        assertThat(state.snackbarData?.actionLabel).isEqualTo("Continue")

        composeRule.runOnIdle { state.snackbarData?.action?.invoke() }
        composeRule.waitForIdle()

        assertThat(navigator.popCalls).hasSize(1)
    }

    @Test
    fun `submitting a valid key from settings resets root to the alert list`() {
        val repository = ScriptedWeatherRepository(ApiResult.success(true))
        lateinit var state: BringYourOwnApiKeyScreen.State
        val presenter = presenter(NoPrefillProvider, repository, isOriginatedFromError = false)
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state.eventSink(BringYourOwnApiKeyScreen.Event.SubmitApiKey("new-key"))
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            state.snackbarData?.message?.contains("valid") == true
        }
        composeRule.runOnIdle { state.snackbarData?.action?.invoke() }
        composeRule.waitForIdle()

        assertThat(navigator.resetRootCalls).containsExactly(CurrentWeatherAlertScreen("api-set"))
        assertThat(navigator.popCalls).isEmpty()
    }

    @Test
    fun `submitting an invalid key shows the server error and can be dismissed`() {
        val repository = ScriptedWeatherRepository(ApiResult.httpFailure(401, "key-rejected"))
        lateinit var state: BringYourOwnApiKeyScreen.State
        val presenter = presenter(NoPrefillProvider, repository)
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state.eventSink(BringYourOwnApiKeyScreen.Event.SubmitApiKey("bad-key"))
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            state.snackbarData?.message?.contains("Invalid API key") == true
        }
        assertThat(state.snackbarData?.message).contains("API message: key-rejected")
        assertThat(state.isUserProvidedApiKey).isFalse()
        assertThat(state.isApiCallInProgress).isFalse()

        composeRule.runOnIdle { state.snackbarData?.action?.invoke() }
        composeRule.waitForIdle()
        advanceComposition()
        assertThat(state.snackbarData).isNull()
    }

    @Test
    fun `go back pops the screen`() {
        lateinit var state: BringYourOwnApiKeyScreen.State
        val presenter = presenter(NoPrefillProvider, UnusedWeatherRepository)
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { state.eventSink(BringYourOwnApiKeyScreen.Event.GoBack) }

        assertThat(navigator.popCalls).hasSize(1)
    }

    private fun advanceComposition() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun presenter(
        provider: ApiKeyProvider,
        repository: WeatherRepository,
        isOriginatedFromError: Boolean = false,
    ): BringYourOwnApiKeyPresenter =
        BringYourOwnApiKeyPresenter(
            navigator = navigator,
            screen =
                BringYourOwnApiKeyScreen(
                    weatherApiService = WeatherForecastService.OPEN_WEATHER_MAP,
                    isOriginatedFromError = isOriginatedFromError,
                ),
            weatherRepository = repository,
            preferencesManager = preferencesManager,
            apiKeyProvider = provider,
            analytics = analytics,
        )

    private class DelayedApiKeyProvider : ApiKeyProvider {
        val gate = CompletableDeferred<Unit>()
        var hasUserProvidedCalled = false
            private set

        override suspend fun apiKey(weatherForecastService: WeatherForecastService): String = "saved-key"

        override fun isValidKey(
            weatherForecastService: WeatherForecastService,
            apiKey: String,
        ): Boolean = true

        override suspend fun hasUserProvidedApiKey(weatherApiService: WeatherForecastService): Boolean {
            hasUserProvidedCalled = true
            gate.await()
            return true
        }
    }

    private object NoPrefillProvider : ApiKeyProvider {
        override suspend fun apiKey(weatherForecastService: WeatherForecastService): String = ""

        override fun isValidKey(
            weatherForecastService: WeatherForecastService,
            apiKey: String,
        ): Boolean = true

        override suspend fun hasUserProvidedApiKey(weatherApiService: WeatherForecastService): Boolean = false
    }

    private class ScriptedWeatherRepository(
        private val result: ApiResult<Boolean, String>,
    ) : WeatherRepository {
        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> = error("Not used")

        override suspend fun getForecastForService(
            weatherForecastService: WeatherForecastService,
            latitude: Double,
            longitude: Double,
        ): ApiResult<AppForecastData, Unit> = error("Not used")

        override suspend fun isValidApiKey(
            weatherForecastService: WeatherForecastService,
            apiKey: String,
        ): ApiResult<Boolean, String> = result
    }

    private object UnusedWeatherRepository : WeatherRepository {
        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> = error("Not used")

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
