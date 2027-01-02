package dev.hossain.weatheralert.di

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.slack.circuit.runtime.screen.CircuitSaver
import com.slack.circuit.runtime.screen.Screen
import com.slack.circuit.runtime.screen.restoreScreen
import dev.hossain.weatheralert.WeatherAlertApp
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.ui.about.AboutAppScreen
import dev.hossain.weatheralert.ui.about.AppCreditsScreen
import dev.hossain.weatheralert.ui.addalert.AddNewWeatherAlertScreen
import dev.hossain.weatheralert.ui.addapikey.BringYourOwnApiKeyScreen
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.compare.CompareProvidersScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import dev.hossain.weatheralert.ui.history.AlertHistoryScreen
import dev.hossain.weatheralert.ui.onboarding.OnboardingScreen
import dev.hossain.weatheralert.ui.settings.UserSettingsScreen
import dev.zacsweers.metro.createGraphFactory
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Verifies that Metro's Circuit codegen contributes serializer registrations for every main
 * `@CircuitSerializable` screen and that the configured saver round-trips them cleanly,
 * including enum payloads and nested polymorphic [Screen] references.
 */
@RunWith(RobolectricTestRunner::class)
class CircuitSerializationTest {
    private data object UnregisteredTestScreen : Screen

    @Test
    fun `app graph configures SerializableCircuitSaver and round-trips all main screens`() {
        val app = ApplicationProvider.getApplicationContext<WeatherAlertApp>()
        val graph = createGraphFactory<AppGraph.Factory>().create(app)
        val saver: CircuitSaver = requireNotNull(graph.circuit.circuitSaver)

        val screens: List<Screen> =
            listOf(
                AboutAppScreen,
                AppCreditsScreen,
                AddNewWeatherAlertScreen,
                AlertHistoryScreen,
                UserSettingsScreen,
                CurrentWeatherAlertScreen("root"),
                WeatherAlertDetailsScreen(42L),
                BringYourOwnApiKeyScreen(
                    weatherApiService = WeatherForecastService.VISUAL_CROSSING,
                    isOriginatedFromError = true,
                ),
                CompareProvidersScreen(
                    cityId = 7L,
                    cityName = "Toronto",
                    latitude = 43.6532,
                    longitude = -79.3832,
                ),
                OnboardingScreen(deepLinkAfterOnboarding = null),
                OnboardingScreen(deepLinkAfterOnboarding = WeatherAlertDetailsScreen(99L)),
            )

        for (screen in screens) {
            val saved = requireNotNull(saver.save(screen)) { "Failed to save $screen" }
            val restored = saver.restoreScreen<Screen>(saved)
            assertThat(restored).isEqualTo(screen)
        }

        // SerializableCircuitSaver rejects unregistered screens instead of silently passing them through.
        assertThrows(IllegalArgumentException::class.java) {
            saver.save(UnregisteredTestScreen)
        }
    }
}
