package dev.hossain.weatheralert.ui.addalert

import android.Manifest
import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationPermissionStatusUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `shows warning card with Enable button when notification permission is missing`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        composeRule.setContent {
            WeatherAlertAppTheme {
                NotificationPermissionStatusUi()
            }
        }

        composeRule.onNodeWithText("Notifications are turned off").assertIsDisplayed()
        composeRule
            .onNodeWithText("Allow app notifications so you can receive alerts when thresholds are met.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Enable").assertIsDisplayed()
    }

    @Test
    fun `hides card when notification permission is already granted`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        composeRule.setContent {
            WeatherAlertAppTheme {
                NotificationPermissionStatusUi()
            }
        }

        composeRule.onNodeWithText("Notifications are turned off").assertDoesNotExist()
        composeRule.onNodeWithText("Notifications enabled for alerts").assertDoesNotExist()
    }

    @Test
    fun `clicking Enable triggers permission request`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        composeRule.setContent {
            WeatherAlertAppTheme {
                NotificationPermissionStatusUi()
            }
        }

        composeRule.onNodeWithText("Enable").performClick()
    }

    @Test
    fun `shows confirmation row when permission is granted on resume`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val owner =
            object : LifecycleOwner {
                val registry = LifecycleRegistry(this)

                override val lifecycle: Lifecycle
                    get() = registry
            }

        composeRule.setContent {
            WeatherAlertAppTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    NotificationPermissionStatusUi()
                }
            }
        }

        composeRule.onNodeWithText("Notifications are turned off").assertIsDisplayed()

        // Simulate user granting permission in system Settings and returning to the screen.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        composeRule.runOnIdle {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Notifications enabled for alerts").assertIsDisplayed()
    }
}
