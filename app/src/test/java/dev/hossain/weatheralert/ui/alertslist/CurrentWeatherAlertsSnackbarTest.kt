package dev.hossain.weatheralert.ui.alertslist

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

    @Test
    fun `undo snackbar is shown while offline`() {
        composeRule.setContent {
            WeatherAlertAppTheme {
                CurrentWeatherAlerts(
                    state =
                        CurrentWeatherAlertScreen.State(
                            tiles = emptyList(),
                            recentlyDeletedAlert =
                                AlertTileData(
                                    alertId = 1,
                                    cityInfo = "Toronto",
                                    lat = 0.0,
                                    lon = 0.0,
                                    category = WeatherAlertCategory.SNOW_FALL,
                                    threshold = "5 mm",
                                    currentStatus = "0 mm",
                                    isAlertActive = false,
                                    alertNote = "",
                                    forecastSourceName = "OpenWeatherMap",
                                ),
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
