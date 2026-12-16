package dev.hossain.weatheralert.notification

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
