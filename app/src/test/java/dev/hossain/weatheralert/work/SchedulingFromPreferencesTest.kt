package dev.hossain.weatheralert.work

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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

/**
 * App startup scheduling reads the update interval from DataStore, which must not block
 * Application.onCreate(). The coroutine only schedules once the preference flow emits.
 */
@RunWith(RobolectricTestRunner::class)
class SchedulingFromPreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `scheduling waits for the preference flow and uses its interval`() =
        runTest {
            WorkManagerTestInitHelper.initializeTestWorkManager(context)
            val gate = CompletableDeferred<Unit>()
            val preferencesManager =
                PreferencesManager(
                    object : DataStore<Preferences> {
                        override val data: Flow<Preferences> =
                            flow {
                                gate.await()
                                emit(preferencesOf(UserPreferences.preferredUpdateIntervalKey to 6L))
                            }

                        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                            emptyPreferences()
                    },
                )

            val job = scheduleWeatherAlertsWorkFromPreferences(context, preferencesManager)
            runCurrent()

            // Nothing is enqueued until the flow emits; the caller was not blocked either.
            val beforeEmission =
                WorkManager
                    .getInstance(context)
                    .getWorkInfosForUniqueWork(WEATHER_CHECKER_WORKER_ID)
                    .get()
            assertThat(beforeEmission).isEmpty()
            assertThat(job.isCompleted).isFalse()

            gate.complete(Unit)
            job.join()

            val scheduledWork =
                WorkManager
                    .getInstance(context)
                    .getWorkInfosForUniqueWork(WEATHER_CHECKER_WORKER_ID)
                    .get()
            assertThat(scheduledWork).hasSize(1)
            assertThat(scheduledWork.single().periodicityInfo?.repeatIntervalMillis)
                .isEqualTo(TimeUnit.HOURS.toMillis(6))
        }
}
