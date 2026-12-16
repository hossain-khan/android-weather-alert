package dev.hossain.weatheralert.ui.about

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppCreditsPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val navigator = RecordingNavigator()
    private val analytics = RecordingAnalytics()
    private val uriHandler = RecordingUriHandler()

    @Test
    fun `visits service url and goes back`() {
        lateinit var state: AppCreditsScreen.State
        val presenter = AppCreditsPresenter(navigator = navigator, analytics = analytics)
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                WeatherAlertAppTheme {
                    state = presenter.present()
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state.eventSink(
                AppCreditsScreen.Event.VisitServiceUrl(
                    weatherForecastService = WeatherForecastService.WEATHER_API,
                    serviceWebUrl = "https://www.weatherapi.com/docs/",
                ),
            )
        }
        composeRule.runOnIdle { state.eventSink(AppCreditsScreen.Event.GoBack) }

        assertThat(analytics.screenViews).contains(AppCreditsScreen::class)
        assertThat(analytics.serviceUrls).containsExactly(WeatherForecastService.WEATHER_API)
        assertThat(uriHandler.openedUris).containsExactly("https://www.weatherapi.com/docs/")
        assertThat(navigator.popCalls).hasSize(1)
    }

    private class RecordingUriHandler : UriHandler {
        val openedUris = mutableListOf<String>()

        override fun openUri(uri: String) {
            openedUris += uri
        }
    }
}
