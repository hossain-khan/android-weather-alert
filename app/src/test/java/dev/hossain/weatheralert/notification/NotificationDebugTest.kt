package dev.hossain.weatheralert.notification

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.core.os.BundleCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.deeplinking.BUNDLE_KEY_DEEP_LINK_DESTINATION_SCREEN
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Debug helper entry points used manually from WeatherAlertApp (kept on the classpath by the
 * production source set, so they are part of the notification module's coverage).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NotificationDebugTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `debugNotification posts a snow notification with notes`() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancelAll()

        debugNotification(context)

        val notifications = shadowOf(notificationManager).allNotifications
        assertThat(notifications).hasSize(1)
        val notification = notifications.single()
        assertThat(notification.extras.getString("android.title")).contains("Toronto")
        val shadowPendingIntent = shadowOf(notification.contentIntent)
        val extras = shadowPendingIntent.savedIntent.extras!!
        val destination =
            BundleCompat.getParcelable(
                extras,
                BUNDLE_KEY_DEEP_LINK_DESTINATION_SCREEN,
                WeatherAlertDetailsScreen::class.java,
            )
        assertThat(destination).isEqualTo(WeatherAlertDetailsScreen(1L))
    }

    @Test
    fun `debugSnooze broadcasts a snooze intent for the requested alert`() {
        debugSnooze(context, alertId = 42L, snoozeDuration = SnoozeAlertReceiver.SNOOZE_TOMORROW)

        val broadcasts = shadowOf(context as Application).broadcastIntents
        val snoozeIntent =
            broadcasts.single {
                it.component?.className == SnoozeAlertReceiver::class.java.name &&
                    it.action == SnoozeAlertReceiver.ACTION_SNOOZE_ALERT
            }
        assertThat(snoozeIntent.getLongExtra(SnoozeAlertReceiver.EXTRA_ALERT_ID, -1)).isEqualTo(42L)
        assertThat(snoozeIntent.getStringExtra(SnoozeAlertReceiver.EXTRA_SNOOZE_DURATION))
            .isEqualTo(SnoozeAlertReceiver.SNOOZE_TOMORROW)
        assertThat(snoozeIntent.getStringExtra(SnoozeAlertReceiver.EXTRA_NOTIFICATION_TAG)).isEqualTo("debug_snooze")
    }
}
