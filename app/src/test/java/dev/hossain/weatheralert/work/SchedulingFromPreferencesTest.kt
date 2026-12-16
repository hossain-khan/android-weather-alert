package dev.hossain.weatheralert.work

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * App startup scheduling observes the update interval flow off the main thread, and re-schedules
 * when the preference changes so a stale startup read cannot win over a newer setting.
 *
 * Uses a plain [Application] so WeatherAlertApp's own observer cannot interfere with WorkManager.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SchedulingFromPreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `scheduling waits for the preference flow then follows interval changes`() =
        runTest {
            WorkManagerTestInitHelper.initializeTestWorkManager(context)
            val preferencesFlow = MutableSharedFlow<Preferences>()
            val preferencesManager =
                PreferencesManager(
                    object : DataStore<Preferences> {
                        override val data: Flow<Preferences> = preferencesFlow

                        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                            emptyPreferences()
                    },
                )

            val job = backgroundScope.observeWeatherUpdateIntervalForScheduling(context, preferencesManager)
            runCurrent()

            // Nothing is enqueued until the flow emits; the collector suspends instead of blocking.
            assertThat(scheduledRepeatMillis()).isNull()
            assertThat(job.isCompleted).isFalse()

            preferencesFlow.emit(preferencesOf(UserPreferences.preferredUpdateIntervalKey to 12L))
            runCurrent()
            assertThat(scheduledRepeatMillis()).isEqualTo(TimeUnit.HOURS.toMillis(12))

            // A settings change must replace the startup schedule, not be overwritten by it.
            preferencesFlow.emit(preferencesOf(UserPreferences.preferredUpdateIntervalKey to 6L))
            runCurrent()
            assertThat(scheduledRepeatMillis()).isEqualTo(TimeUnit.HOURS.toMillis(6))
        }

    private fun scheduledRepeatMillis(): Long? {
        val work =
            WorkManager
                .getInstance(context)
                .getWorkInfosForUniqueWork(WEATHER_CHECKER_WORKER_ID)
                .get()
        return work.singleOrNull()?.periodicityInfo?.repeatIntervalMillis
    }
}
