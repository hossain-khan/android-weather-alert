package dev.hossain.weatheralert.notification

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.hossain.weatheralert.WeatherAlertApp
import dev.hossain.weatheralert.db.AlertDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.util.Calendar

/**
 * BroadcastReceiver to handle snooze action from notification.
 * Snooze options presented in notification actions:
 * - 1 day
 * - 1 week
 *
 * Additional snooze durations supported by backend for future use:
 * - 1 hour
 * - 3 hours
 * - Until tomorrow (next day at 8 AM)
 */
class SnoozeAlertReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val alertId = intent.getLongExtra(EXTRA_ALERT_ID, -1)
        val snoozeDuration = intent.getStringExtra(EXTRA_SNOOZE_DURATION) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val notificationTag = intent.getStringExtra(EXTRA_NOTIFICATION_TAG)

        Timber.d("SnoozeAlertReceiver: alertId=$alertId, duration=$snoozeDuration, notificationId=$notificationId")

        if (alertId == -1L) {
            Timber.e("Invalid alertId received in SnoozeAlertReceiver")
            return
        }

        val snoozedUntil = calculateSnoozeUntil(snoozeDuration)
        Timber.d("Snoozing alert $alertId until $snoozedUntil (${java.util.Date(snoozedUntil)})")

        // Get the AlertDao from the AppGraph. A null cast used to crash the process in any context
        // whose application is not WeatherAlertApp.
        val app = context.applicationContext as? WeatherAlertApp
        if (app == null) {
            Timber.e("SnoozeAlertReceiver: unexpected application context ${context.applicationContext}")
            return
        }
        val alertDao = app.appGraph.alertDao

        // Use goAsync() to ensure the system keeps the process alive during async work
        val pendingResult = goAsync()
        launchSnooze(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            alertDao = alertDao,
            alertId = alertId,
            snoozedUntil = snoozedUntil,
            cancelNotification = { cancelNotification(context, notificationTag, notificationId) },
            onFinished = { pendingResult.finish() },
        )
    }

    /**
     * Runs the snooze off the main thread and always releases the broadcast via [onFinished].
     *
     * Split out of [onReceive] so the `goAsync`/finish path can be tested without a real
     * broadcast dispatch.
     */
    internal fun launchSnooze(
        scope: CoroutineScope,
        alertDao: AlertDao,
        alertId: Long,
        snoozedUntil: Long,
        cancelNotification: () -> Unit,
        onFinished: () -> Unit,
        timeoutMillis: Long = SNOOZE_TIMEOUT_MILLIS,
    ): Job =
        scope.launch {
            try {
                runSnoozeSafely(timeoutMillis = timeoutMillis) {
                    val snoozed =
                        applySnooze(
                            alertDao = alertDao,
                            alertId = alertId,
                            snoozedUntil = snoozedUntil,
                            cancelNotification = cancelNotification,
                        )
                    if (!snoozed) {
                        Timber.w("SnoozeAlertReceiver: alert $alertId no longer exists; snooze skipped.")
                    }
                }
            } finally {
                // Always release the broadcast, even if the work above failed.
                onFinished()
            }
        }

    /**
     * Applies the snooze and dismisses the notification.
     *
     * The update is a single atomic statement: if the alert was deleted between dispatch and this
     * call, SQLite updates zero rows and nothing is dismissed or reported as snoozed.
     *
     * @return false when no row was updated.
     */
    internal suspend fun applySnooze(
        alertDao: AlertDao,
        alertId: Long,
        snoozedUntil: Long,
        cancelNotification: () -> Unit,
    ): Boolean {
        val updatedRows = alertDao.updateSnoozeUntil(alertId, snoozedUntil)
        if (updatedRows == 0) {
            Timber.w("SnoozeAlertReceiver: alert $alertId no longer exists; nothing to snooze.")
            return false
        }

        Timber.d("Alert $alertId snoozed until ${java.util.Date(snoozedUntil)}")
        cancelNotification()
        return true
    }

    internal fun cancelNotification(
        context: Context,
        notificationTag: String?,
        notificationId: Int,
    ) {
        if (notificationId == -1) return
        val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return
        if (notificationTag != null) {
            notificationManager.cancel(notificationTag, notificationId)
        } else {
            notificationManager.cancel(notificationId)
        }
    }

    internal fun calculateSnoozeUntil(snoozeDuration: String): Long {
        val now = System.currentTimeMillis()
        return when (snoozeDuration) {
            SNOOZE_1_HOUR -> {
                now + HOUR_IN_MILLIS
            }

            SNOOZE_3_HOURS -> {
                now + 3 * HOUR_IN_MILLIS
            }

            SNOOZE_1_DAY -> {
                now + DAY_IN_MILLIS
            }

            SNOOZE_TOMORROW -> {
                // Calculate tomorrow at 8 AM
                val calendar =
                    Calendar.getInstance().apply {
                        timeInMillis = now
                        add(Calendar.DAY_OF_YEAR, 1)
                        set(Calendar.HOUR_OF_DAY, 8)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                calendar.timeInMillis
            }

            SNOOZE_1_WEEK -> {
                now + 7 * DAY_IN_MILLIS
            }

            else -> {
                now + HOUR_IN_MILLIS
            } // Default to 1 hour
        }
    }

    companion object {
        const val ACTION_SNOOZE_ALERT = "dev.hossain.weatheralert.ACTION_SNOOZE_ALERT"
        const val EXTRA_ALERT_ID = "extra_alert_id"
        const val EXTRA_SNOOZE_DURATION = "extra_snooze_duration"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_NOTIFICATION_TAG = "extra_notification_tag"

        // Snooze duration options - currently 1 day and 1 week are shown in notification actions
        // due to space constraints, but the backend supports all duration options.
        const val SNOOZE_1_HOUR = "snooze_1_hour"
        const val SNOOZE_3_HOURS = "snooze_3_hours"
        const val SNOOZE_1_DAY = "snooze_1_day"
        const val SNOOZE_TOMORROW = "snooze_tomorrow"
        const val SNOOZE_1_WEEK = "snooze_1_week"

        private const val HOUR_IN_MILLIS = 60 * 60 * 1000L
        private const val DAY_IN_MILLIS = 24 * HOUR_IN_MILLIS
    }
}

/**
 * Runs [block] within the broadcast time budget, logging failures instead of letting them reach the
 * default uncaught-exception handler (which would crash the process).
 *
 * [CancellationException] is rethrown so structured concurrency still works; only timeouts and real
 * failures are swallowed.
 */
internal suspend fun runSnoozeSafely(
    timeoutMillis: Long = SNOOZE_TIMEOUT_MILLIS,
    block: suspend () -> Unit,
) {
    try {
        withTimeout(timeoutMillis) { block() }
    } catch (error: TimeoutCancellationException) {
        Timber.e(error, "SnoozeAlertReceiver: timed out after $timeoutMillis ms.")
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Timber.e(error, "SnoozeAlertReceiver: failed to apply snooze.")
    }
}

/**
 * Maximum time spent on the broadcast before giving up; [BroadcastReceiver.goAsync] allows about
 * 10 seconds, so stay comfortably below it.
 */
internal const val SNOOZE_TIMEOUT_MILLIS = 8_000L
