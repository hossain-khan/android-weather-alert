package dev.hossain.weatheralert.work

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SchedulerDebugTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `debug one-time worker is enqueued with the expected constraints`() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)

        scheduleOneTimeWeatherAlertWorkerDebug(context)
        val work =
            WorkManager
                .getInstance(context)
                .getWorkInfosForUniqueWork(WEATHER_CHECKER_WORKER_DEBUG_ID)
                .get()

        assertThat(work).hasSize(1)
        val info = work.single()
        assertThat(info.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(info.constraints.requiresBatteryNotLow()).isTrue()
        assertThat(info.constraints.requiresCharging()).isFalse()
        assertThat(info.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
    }
}
