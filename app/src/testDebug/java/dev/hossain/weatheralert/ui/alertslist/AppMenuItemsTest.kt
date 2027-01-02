package dev.hossain.weatheralert.ui.alertslist

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen.Event
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppMenuItemsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `each menu item dispatches its own event and closes the menu`() {
        val events = mutableListOf<Event>()
        composeRule.setContent {
            WeatherAlertAppTheme {
                AppMenuItems(eventSink = { events.add(it) })
            }
        }

        val menuItems =
            listOf(
                "Settings" to Event.SettingsClicked,
                "History" to Event.HistoryClicked,
                "View Onboarding" to Event.ViewOnboardingClicked,
                "Send Feedback" to Event.SendFeedbackClicked,
                "Credits" to Event.CreditsClicked,
                "About" to Event.AboutAppClicked,
            )
        for ((label, _) in menuItems) {
            composeRule.onNodeWithContentDescription("More options").performClick()
            composeRule.onNodeWithText(label).performClick()
            composeRule.onNodeWithText(label).assertDoesNotExist()
        }

        assertThat(events).containsExactlyElementsIn(menuItems.map { it.second }).inOrder()
    }
}
