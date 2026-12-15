package dev.hossain.weatheralert.ui.alertslist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.hossain.weatheralert.data.AlertTileData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CurrentWeatherAlertsSnackbarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun deletedAlertData(
        alertId: Long = 1,
        cityInfo: String = "Toronto",
    ): AlertTileData =
        AlertTileData(
            alertId = alertId,
            cityInfo = cityInfo,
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
    fun `undo snackbar is shown while offline`() {
        composeRule.setContent {
            WeatherAlertAppTheme {
                CurrentWeatherAlerts(
                    state =
                        CurrentWeatherAlertScreen.State(
                            tiles = emptyList(),
                            recentlyDeletedAlert = deletedAlertData(),
                            isNetworkUnavailable = true,
                            eventSink = {},
                        ),
                )
            }
        }

        composeRule.onNodeWithText("Undo").assertExists()
        composeRule.onNodeWithText("ⓘ Network is unavailable. Showing the last saved forecasts.").assertExists()
    }

    @Test
    fun `undo prompt survives acknowledging an error`() {
        composeRule.mainClock.autoAdvance = false
        val deletedAlert = deletedAlertData()
        var state by
            mutableStateOf(
                CurrentWeatherAlertScreen.State(
                    tiles = emptyList(),
                    recentlyDeletedAlert = deletedAlert,
                    userMessage = "Couldn't delete alert. Please try again.",
                    eventSink = {},
                ),
            )

        fun onEvent(event: CurrentWeatherAlertScreen.Event) {
            state =
                when (event) {
                    CurrentWeatherAlertScreen.Event.UserMessageShown -> state.copy(userMessage = null)
                    CurrentWeatherAlertScreen.Event.MessageShown -> state.copy(recentlyDeletedAlert = null)
                    else -> state
                }
        }

        composeRule.setContent {
            WeatherAlertAppTheme {
                CurrentWeatherAlerts(state = state.copy(eventSink = { event -> onEvent(event) }))
            }
        }

        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("Couldn't delete alert. Please try again.").assertExists()

        // Let the error snackbar time out; its acknowledgement must not drop the pending undo.
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText("Undo").assertExists()
    }

    @Test
    fun `error message is shown while offline`() {
        composeRule.setContent {
            WeatherAlertAppTheme {
                CurrentWeatherAlerts(
                    state =
                        CurrentWeatherAlertScreen.State(
                            tiles = emptyList(),
                            recentlyDeletedAlert = null,
                            userMessage = "Couldn't delete alert. Please try again.",
                            isNetworkUnavailable = true,
                            eventSink = {},
                        ),
                )
            }
        }

        composeRule.onNodeWithText("Couldn't delete alert. Please try again.").assertExists()
        composeRule.onNodeWithText("ⓘ Network is unavailable. Showing the last saved forecasts.").assertExists()
    }
}
