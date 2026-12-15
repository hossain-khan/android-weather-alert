package dev.hossain.weatheralert.ui.alertslist

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.data.AlertTileData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Deletion used to be reachable only through swipe-to-dismiss, which TalkBack users cannot
 * reliably perform. The tile must expose the same action through accessibility actions.
 */
@RunWith(RobolectricTestRunner::class)
class AlertTileAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val alertTileData =
        AlertTileData(
            alertId = 7,
            cityInfo = "Toronto",
            lat = 0.0,
            lon = 0.0,
            category = WeatherAlertCategory.SNOW_FALL,
            threshold = "5 mm",
            currentStatus = "0 mm",
            isAlertActive = false,
            alertNote = "",
            forecastSourceName = "OpenWeatherMap",
        )

    @Test
    fun `alert tile exposes a delete accessibility action`() {
        val events = mutableListOf<CurrentWeatherAlertScreen.Event>()
        composeRule.setContent {
            WeatherAlertAppTheme {
                AlertTileItem(
                    alertTileData = alertTileData,
                    eventSink = { events += it },
                )
            }
        }

        val node =
            composeRule
                .onNodeWithContentDescription("Snowfall alert for Toronto", substring = true)
                .fetchSemanticsNode()

        val actions = node.config[SemanticsActions.CustomActions]
        assertThat(actions.map { it.label }).contains("Delete alert")

        val deleteAction = actions.first { it.label == "Delete alert" }
        assertThat(deleteAction.action()).isTrue()
        assertThat(events).containsExactly(CurrentWeatherAlertScreen.Event.AlertRemoved(alertTileData))
    }
}
