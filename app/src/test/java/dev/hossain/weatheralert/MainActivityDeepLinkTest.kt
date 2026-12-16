package dev.hossain.weatheralert

import android.content.Context
import android.content.Intent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.UserPreferences
import dev.hossain.weatheralert.deeplinking.BUNDLE_KEY_DEEP_LINK_DESTINATION_SCREEN
import dev.hossain.weatheralert.deeplinking.buildDeepLinkedScreens
import dev.hossain.weatheralert.deeplinking.deepLinkDestination
import dev.hossain.weatheralert.deeplinking.resolveStartScreens
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import dev.hossain.weatheralert.ui.onboarding.OnboardingScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
    fun `deep link before onboarding completes shows only onboarding and defers the destination`() {
        val intent = deepLinkIntent(alertId)

        val screens = buildDeepLinkedScreens(intent, isOnboardingCompleted = false)

        // Circuit shows the last screen of the stack, so stacking the destination would bypass
        // onboarding. Onboarding receives the destination and opens it after Skip/Complete.
        assertThat(screens).hasSize(1)
        val onboarding = screens!!.single()
        assertThat(onboarding).isInstanceOf(OnboardingScreen::class.java)
        assertThat((onboarding as OnboardingScreen).deepLinkAfterOnboarding)
            .isEqualTo(WeatherAlertDetailsScreen(alertId))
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

    @Test
    fun `start screens resolve asynchronously once the onboarding flow emits`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val dataStore =
                object : DataStore<Preferences> {
                    override val data: Flow<Preferences> =
                        flow {
                            gate.await()
                            emit(preferencesOf(UserPreferences.onboardingCompletedKey to true))
                        }

                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = emptyPreferences()
                }
            val preferencesManager = PreferencesManager(dataStore)

            val screens = async { resolveStartScreens(intent = deepLinkIntent(alertId), preferencesManager = preferencesManager) }
            runCurrent()

            // The resolver suspends on DataStore instead of blocking its caller.
            assertThat(screens.isCompleted).isFalse()

            gate.complete(Unit)
            assertThat(screens.await())
                .containsExactly(
                    CurrentWeatherAlertScreen("root"),
                    WeatherAlertDetailsScreen(alertId),
                ).inOrder()
        }

    private fun deepLinkIntent(alertId: Long): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(BUNDLE_KEY_DEEP_LINK_DESTINATION_SCREEN, WeatherAlertDetailsScreen(alertId))
        }
}
