package dev.hossain.weatheralert.ui.addapikey

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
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
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Prefilling the saved API key reads preferences asynchronously; it must not overwrite text the
 * user has already typed while that read was in flight.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BringYourOwnApiKeyPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `user edits during slow prefill are not overwritten`() {
        val provider = DelayedApiKeyProvider()
        var state: BringYourOwnApiKeyScreen.State? = null
        val presenter =
            BringYourOwnApiKeyPresenter(
                navigator = RecordingNavigator(),
                screen = BringYourOwnApiKeyScreen(WeatherForecastService.OPEN_WEATHER_MAP),
                weatherRepository = UnusedWeatherRepository,
                preferencesManager = PreferencesManager(context),
                apiKeyProvider = provider,
                analytics = RecordingAnalytics(),
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state!!.eventSink(BringYourOwnApiKeyScreen.Event.ApiKeyChanged("typed-by-user"))
        }
        provider.gate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000) { provider.hasUserProvidedCalled }
        composeRule.waitForIdle()

        assertThat(state!!.apiKeyInput).isEqualTo("typed-by-user")
        assertThat(state!!.isUserProvidedApiKey).isFalse()
    }

    @Test
    fun `saved key is prefilled when the user has not edited`() {
        val provider = DelayedApiKeyProvider()
        var state: BringYourOwnApiKeyScreen.State? = null
        val presenter =
            BringYourOwnApiKeyPresenter(
                navigator = RecordingNavigator(),
                screen = BringYourOwnApiKeyScreen(WeatherForecastService.OPEN_WEATHER_MAP),
                weatherRepository = UnusedWeatherRepository,
                preferencesManager = PreferencesManager(context),
                apiKeyProvider = provider,
                analytics = RecordingAnalytics(),
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()

        provider.gate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000) { state?.apiKeyInput == "saved-key" }

        assertThat(state!!.isUserProvidedApiKey).isTrue()
    }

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

    private object UnusedWeatherRepository : WeatherRepository {
        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> = error("Not used")

        override suspend fun isValidApiKey(
            weatherForecastService: WeatherForecastService,
            apiKey: String,
        ): ApiResult<Boolean, String> = error("Not used")
    }
}
