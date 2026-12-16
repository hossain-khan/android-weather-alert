package dev.hossain.weatheralert.ui.about

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.BuildConfig
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AboutAppPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val navigator = RecordingNavigator()
    private val analytics = RecordingAnalytics()
    private val uriHandler = RecordingUriHandler()

    @Test
    fun `shows app version and handles github and education dialog events`() {
        val state = present()

        assertThat(state.appVersion).startsWith("v${BuildConfig.VERSION_NAME} (")
        assertThat(state.appVersion).contains(BuildConfig.GIT_COMMIT_HASH)
        assertThat(state.showLearnMoreSheet).isFalse()
        assertThat(analytics.screenViews).contains(AboutAppScreen::class)

        composeRule.runOnIdle { state.eventSink(AboutAppScreen.Event.OpenGitHubProject) }
        assertThat(uriHandler.openedUris).containsExactly("https://github.com/hossain-khan/android-weather-alert")

        composeRule.runOnIdle { state.eventSink(AboutAppScreen.Event.OpenAppEducationDialog) }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        var updated = currentState()
        assertThat(updated.showLearnMoreSheet).isTrue()
        assertThat(analytics.tutorials).containsExactly(false)

        composeRule.runOnIdle { updated.eventSink(AboutAppScreen.Event.CloseAppEducationDialog) }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        updated = currentState()
        assertThat(updated.showLearnMoreSheet).isFalse()
        assertThat(analytics.tutorials).containsExactly(false, true).inOrder()

        composeRule.runOnIdle { updated.eventSink(AboutAppScreen.Event.GoBack) }
        assertThat(navigator.popCalls).hasSize(1)
    }

    private lateinit var state: AboutAppScreen.State

    private fun currentState(): AboutAppScreen.State = state

    private fun present(): AboutAppScreen.State {
        val presenter = AboutAppPresenter(navigator = navigator, analytics = analytics)
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                WeatherAlertAppTheme {
                    state = presenter.present()
                }
            }
        }
        composeRule.waitForIdle()
        return state
    }

    private class RecordingUriHandler : UriHandler {
        val openedUris = mutableListOf<String>()

        override fun openUri(uri: String) {
            openedUris += uri
        }
    }
}
