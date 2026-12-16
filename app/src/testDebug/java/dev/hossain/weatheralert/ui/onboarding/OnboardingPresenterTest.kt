package dev.hossain.weatheralert.ui.onboarding

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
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
import java.io.File

/**
 * Onboarding resets the back stack on Skip/Complete, so a notification destination captured on a
 * first run must be delivered by the presenter after that reset.
 */
@RunWith(RobolectricTestRunner::class)
class OnboardingPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics
    private lateinit var state: OnboardingScreen.State

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(context.cacheDir, "onboarding-${System.nanoTime()}.preferences_pb") },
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
    fun `skip completes onboarding and opens the deferred deep link`() {
        val destination = WeatherAlertDetailsScreen(42L)
        present(OnboardingScreen(deepLinkAfterOnboarding = destination))

        composeRule.runOnIdle { state.eventSink(OnboardingScreen.Event.Skip) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            navigator.resetRootCalls.isNotEmpty() && navigator.goToCalls.isNotEmpty()
        }

        assertThat(runBlocking { preferencesManager.isOnboardingCompleted.first() }).isTrue()
        assertThat(navigator.resetRootCalls).containsExactly(CurrentWeatherAlertScreen("root"))
        assertThat(navigator.goToCalls).containsExactly(destination)
        // The deferred destination must survive the resetRoot, i.e. it is opened afterwards.
        assertThat(navigator.peekBackStack())
            .containsExactly(destination, CurrentWeatherAlertScreen("root"))
            .inOrder()
    }

    @Test
    fun `complete records the tutorial and resets to the alert list`() {
        present(OnboardingScreen())

        composeRule.runOnIdle { state.eventSink(OnboardingScreen.Event.Complete) }
        composeRule.waitUntil(timeoutMillis = 5_000) { navigator.resetRootCalls.isNotEmpty() }

        assertThat(runBlocking { preferencesManager.isOnboardingCompleted.first() }).isTrue()
        assertThat(analytics.tutorials).containsExactly(true)
        assertThat(navigator.resetRootCalls).containsExactly(CurrentWeatherAlertScreen("root"))
        assertThat(navigator.goToCalls).isEmpty()
    }

    private fun present(screen: OnboardingScreen) {
        val presenter =
            OnboardingPresenter(
                navigator = navigator,
                screen = screen,
                preferencesManager = preferencesManager,
                analytics = analytics,
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()
    }
}
