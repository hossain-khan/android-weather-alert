package dev.hossain.weatheralert.notification

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * The snooze broadcast must never crash the process: DB failures and timeouts are logged, the
 * broadcast result is always finished, and an alert deleted in the meantime is not reported as
 * snoozed.
 */
@RunWith(RobolectricTestRunner::class)
class SnoozeAlertReceiverTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: AppDatabase
    private val receiver = SnoozeAlertReceiver()

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `applySnooze updates the alert and dismisses the notification`() =
        runBlocking {
            val alertId = createAlert()
            var notificationDismissed = false
            val snoozedUntil = System.currentTimeMillis() + 60 * 60 * 1000

            val snoozed =
                receiver.applySnooze(
                    alertDao = database.alertDao(),
                    alertId = alertId,
                    snoozedUntil = snoozedUntil,
                    cancelNotification = { notificationDismissed = true },
                )

            assertThat(snoozed).isTrue()
            assertThat(notificationDismissed).isTrue()
            val snoozedAlert = database.alertDao().getAlertWithCity(alertId)
            assertThat(snoozedAlert?.alert?.snoozedUntil).isEqualTo(snoozedUntil)
        }

    @Test
    fun `applySnooze ignores an alert that was deleted`() =
        runBlocking {
            var notificationDismissed = false

            val snoozed =
                receiver.applySnooze(
                    alertDao = database.alertDao(),
                    alertId = 404L,
                    snoozedUntil = System.currentTimeMillis(),
                    cancelNotification = { notificationDismissed = true },
                )

            assertThat(snoozed).isFalse()
            assertThat(notificationDismissed).isFalse()
        }

    @Test
    fun `runSnoozeSafely swallows database failures`() =
        runTest {
            // Previously this exception reached the default handler and crashed the process.
            runSnoozeSafely {
                throw IllegalStateException("database is locked")
            }
        }

    @Test
    fun `runSnoozeSafely gives up on timeout instead of blocking the broadcast`() =
        runTest {
            runSnoozeSafely(timeoutMillis = 100) {
                awaitCancellation()
            }
        }

    @Test
    fun `runSnoozeSafely propagates cancellation`() =
        runTest {
            val job: Job = launch { runSnoozeSafely { awaitCancellation() } }

            job.cancel()
            job.join()

            assertThat(job.isCancelled).isTrue()
        }

    @Test
    fun `calculateSnoozeUntil handles every supported duration and falls back to one hour`() {
        val before = System.currentTimeMillis()

        fun assertBetween(
            expectedOffset: Long,
            actual: Long,
        ) {
            assertThat(actual).isAtLeast(before + expectedOffset)
            assertThat(actual).isAtMost(System.currentTimeMillis() + expectedOffset)
        }
        assertBetween(HOUR, receiver.calculateSnoozeUntil(SnoozeAlertReceiver.SNOOZE_1_HOUR))
        assertBetween(3 * HOUR, receiver.calculateSnoozeUntil(SnoozeAlertReceiver.SNOOZE_3_HOURS))
        assertBetween(DAY, receiver.calculateSnoozeUntil(SnoozeAlertReceiver.SNOOZE_1_DAY))
        assertBetween(7 * DAY, receiver.calculateSnoozeUntil(SnoozeAlertReceiver.SNOOZE_1_WEEK))
        assertBetween(HOUR, receiver.calculateSnoozeUntil("unknown"))

        val tomorrow = Calendar.getInstance().apply { timeInMillis = receiver.calculateSnoozeUntil(SnoozeAlertReceiver.SNOOZE_TOMORROW) }
        assertThat(tomorrow.get(Calendar.HOUR_OF_DAY)).isEqualTo(8)
        assertThat(tomorrow.get(Calendar.MINUTE)).isEqualTo(0)
        assertThat(tomorrow.get(Calendar.SECOND)).isEqualTo(0)
        assertThat(tomorrow.get(Calendar.DAY_OF_YEAR))
            .isEqualTo(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }.get(Calendar.DAY_OF_YEAR))
    }

    @Test
    @Config(application = Application::class)
    fun `cancelNotification clears tagged and untagged notifications and ignores missing id`() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createAppNotificationChannel(context)
        val notification =
            NotificationCompat
                .Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Test")
                .build()
        notificationManager.notify("tag", 7, notification)
        notificationManager.notify(8, notification)
        val shadowManager = shadowOf(notificationManager)
        assertThat(shadowManager.allNotifications).hasSize(2)

        receiver.cancelNotification(context, "tag", 7)
        assertThat(shadowManager.allNotifications).hasSize(1)
        receiver.cancelNotification(context, null, 8)
        assertThat(shadowManager.allNotifications).isEmpty()
        receiver.cancelNotification(context, null, -1)
    }

    @Test
    @Config(application = Application::class)
    fun `onReceive ignores intents without an alert id or snooze duration`() {
        val missingAlertId =
            Intent(SnoozeAlertReceiver.ACTION_SNOOZE_ALERT).apply {
                putExtra(SnoozeAlertReceiver.EXTRA_SNOOZE_DURATION, SnoozeAlertReceiver.SNOOZE_1_HOUR)
            }
        val missingDuration =
            Intent(SnoozeAlertReceiver.ACTION_SNOOZE_ALERT).apply {
                putExtra(SnoozeAlertReceiver.EXTRA_ALERT_ID, 1L)
            }

        receiver.onReceive(context, missingAlertId)
        receiver.onReceive(context, missingDuration)
    }

    @Test
    @Config(application = Application::class)
    fun `onReceive does not throw when the application is not WeatherAlertApp`() {
        val intent =
            Intent(SnoozeAlertReceiver.ACTION_SNOOZE_ALERT).apply {
                putExtra(SnoozeAlertReceiver.EXTRA_ALERT_ID, 1L)
                putExtra(SnoozeAlertReceiver.EXTRA_SNOOZE_DURATION, SnoozeAlertReceiver.SNOOZE_1_HOUR)
            }

        // Previously this cast threw ClassCastException and crashed the process.
        receiver.onReceive(context, intent)
    }

    @Test
    fun `launchSnooze always finishes the broadcast when the write fails`() =
        runBlocking {
            var finished = false
            val failingDao =
                object : AlertDao by database.alertDao() {
                    override suspend fun updateSnoozeUntil(
                        alertId: Long,
                        snoozedUntil: Long?,
                    ): Int = throw IllegalStateException("database is locked")
                }

            receiver
                .launchSnooze(
                    scope = this,
                    alertDao = failingDao,
                    alertId = 1L,
                    snoozedUntil = 0L,
                    cancelNotification = {},
                    onFinished = { finished = true },
                ).join()

            assertThat(finished).isTrue()
        }

    @Test
    fun `launchSnooze finishes after a successful snooze`() =
        runBlocking {
            var finished = false
            var dismissed = false
            val alertId = createAlert()

            receiver
                .launchSnooze(
                    scope = this,
                    alertDao = database.alertDao(),
                    alertId = alertId,
                    snoozedUntil = 123_456L,
                    cancelNotification = { dismissed = true },
                    onFinished = { finished = true },
                ).join()

            assertThat(finished).isTrue()
            assertThat(dismissed).isTrue()
        }

    @Test
    fun `launchSnooze finishes when the write hangs and times out`() =
        runTest {
            var finished = false
            val hangingDao =
                object : AlertDao by database.alertDao() {
                    override suspend fun updateSnoozeUntil(
                        alertId: Long,
                        snoozedUntil: Long?,
                    ): Int = awaitCancellation()
                }

            receiver.launchSnooze(
                scope = this,
                alertDao = hangingDao,
                alertId = 1L,
                snoozedUntil = 0L,
                cancelNotification = {},
                onFinished = { finished = true },
                timeoutMillis = 100,
            )
            advanceUntilIdle()

            assertThat(finished).isTrue()
        }

    private fun createAlert(): Long =
        runBlocking {
            database.cityDao().insertCity(
                City(
                    city = "Toronto",
                    cityName = "Toronto",
                    lat = 43.6532,
                    lng = -79.3832,
                    country = "Canada",
                    iso2 = "CA",
                    iso3 = "CAN",
                    provStateName = "Ontario",
                    capital = null,
                    population = 1_000_000,
                    id = 1L,
                ),
            )
            database.alertDao().insertAlert(
                Alert(
                    cityId = 1L,
                    alertCategory = WeatherAlertCategory.SNOW_FALL,
                    threshold = 5f,
                ),
            )
        }

    private companion object {
        const val HOUR = 60 * 60 * 1000L
        const val DAY = 24 * HOUR
    }
}
