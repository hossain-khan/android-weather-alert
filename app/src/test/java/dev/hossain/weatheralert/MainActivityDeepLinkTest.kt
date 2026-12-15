package dev.hossain.weatheralert

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.deeplinking.BUNDLE_KEY_DEEP_LINK_DESTINATION_SCREEN
import dev.hossain.weatheralert.deeplinking.buildDeepLinkedScreens
import dev.hossain.weatheralert.deeplinking.deepLinkDestination
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import dev.hossain.weatheralert.ui.onboarding.OnboardingScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Verifies notification deep link handling.
 *
 * These tests call the production functions instead of re-implementing the parsing logic, so a
 * change to [buildDeepLinkedScreens] is actually covered.
 */
@RunWith(RobolectricTestRunner::class)
class MainActivityDeepLinkTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private val alertId = 123L

    @Test
    fun `deep link for an onboarded user starts at the alert list`() {
        val intent = deepLinkIntent(alertId)

        val screens = buildDeepLinkedScreens(intent, isOnboardingCompleted = true)

        assertThat(screens).hasSize(2)
        val root = screens!![0]
        assertThat(root).isInstanceOf(CurrentWeatherAlertScreen::class.java)
        assertThat((root as CurrentWeatherAlertScreen).id).isEqualTo("root")
        val destination = screens[1]
        assertThat(destination).isInstanceOf(WeatherAlertDetailsScreen::class.java)
        assertThat((destination as WeatherAlertDetailsScreen).alertId).isEqualTo(alertId)
    }

    @Test
    fun `deep link before onboarding completes keeps onboarding as the root`() {
        val intent = deepLinkIntent(alertId)

        val screens = buildDeepLinkedScreens(intent, isOnboardingCompleted = false)

        // Previously the alert list was always forced as root, bypassing onboarding.
        assertThat(screens).hasSize(2)
        assertThat(screens!![0]).isEqualTo(OnboardingScreen)
        assertThat(screens[1]).isInstanceOf(WeatherAlertDetailsScreen::class.java)
    }

    @Test
    fun `intent without extras is not a deep link`() {
        val intent = Intent(context, MainActivity::class.java)

        assertThat(buildDeepLinkedScreens(intent, isOnboardingCompleted = true)).isNull()
        assertThat(deepLinkDestination(intent)).isNull()
    }

    @Test
    fun `intent with unrelated extras is not a deep link`() {
        val intent =
            Intent(context, MainActivity::class.java).apply {
                putExtra("some_other_key", "some_value")
            }

        assertThat(buildDeepLinkedScreens(intent, isOnboardingCompleted = true)).isNull()
    }

    @Test
    fun `deepLinkDestination reads the destination screen`() {
        val intent = deepLinkIntent(alertId)

        assertThat(deepLinkDestination(intent)).isEqualTo(WeatherAlertDetailsScreen(alertId))
    }

    private fun deepLinkIntent(alertId: Long): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(BUNDLE_KEY_DEEP_LINK_DESTINATION_SCREEN, WeatherAlertDetailsScreen(alertId))
        }
}
