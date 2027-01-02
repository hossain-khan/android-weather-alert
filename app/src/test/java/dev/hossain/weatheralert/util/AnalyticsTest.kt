package dev.hossain.weatheralert.util

import android.app.Application
import android.os.Bundle
import com.google.common.truth.Truth.assertThat
import com.google.firebase.analytics.FirebaseAnalytics
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.ui.about.AboutAppScreen
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    shadows = [AnalyticsTest.RecordingFirebaseAnalytics::class],
    instrumentedPackages = ["com.google.firebase.analytics"],
)
class AnalyticsTest {
    private val firebaseAnalytics = Shadow.newInstanceOf(FirebaseAnalytics::class.java)
    private val analytics = AnalyticsImpl(firebaseAnalytics)
    private val events = Shadow.extract<RecordingFirebaseAnalytics>(firebaseAnalytics).events

    @Test
    fun `screen and city events identify the content selected`() =
        runTest {
            analytics.logScreenView(AboutAppScreen::class)
            analytics.logCityDetails(7L, "Toronto")
            analytics.logViewServiceExternalUrl(WeatherForecastService.OPEN_METEO)

            assertThat(events.map { it.name }).containsExactly("screen_view", "select_content", "select_content").inOrder()
            assertThat(events[0].params.getString("screen_name")).isEqualTo("AboutAppScreen")
            assertThat(events[0].params.getString("screen_class")).isEqualTo(AboutAppScreen::class.qualifiedName)
            assertThat(events[1].params.getLong("item_id")).isEqualTo(7L)
            assertThat(events[1].params.getString("item_name")).isEqualTo("Toronto")
            assertThat(events[1].params.getString("content_type")).isEqualTo("city")
            assertThat(events[2].params.getString("item_id")).isEqualTo("OPEN_METEO")
            assertThat(events[2].params.getString("content_type")).isEqualTo("service_website")
        }

    @Test
    fun `worker events include the schedule and outcome`() =
        runTest {
            analytics.logWorkerJob(6L, 3L)
            analytics.logWorkSuccess()
            analytics.logWorkFailed(WeatherForecastService.TOMORROW_IO, 429L)

            assertThat(events.map { it.name })
                .containsExactly("wa_worker_job_initiated", "wa_worker_job_success", "wa_worker_job_failed")
                .inOrder()
            assertThat(events[0].params.getLong("update_interval")).isEqualTo(6L)
            assertThat(events[0].params.getLong("alerts_count")).isEqualTo(3L)
            assertThat(events[1].params.getLong("success")).isEqualTo(1L)
            assertThat(events[2].params.getLong("success", -1L)).isEqualTo(0L)
            assertThat(events[2].params.getString("method")).isEqualTo("TOMORROW_IO")
            assertThat(events[2].params.getLong("error_code")).isEqualTo(429L)
        }

    @Test
    fun `API key events distinguish successful entry from failed recovery`() =
        runTest {
            analytics.logAddServiceApiKey(WeatherForecastService.WEATHER_API, isApiKeyAdded = true, initiatedFromApiError = false)
            analytics.logAddServiceApiKey(WeatherForecastService.WEATHER_API, isApiKeyAdded = false, initiatedFromApiError = true)

            assertThat(events.map { it.name }).containsExactly("wa_add_service_api_key", "wa_add_service_api_key")
            assertThat(events.map { it.params.getLong("success", -1L) }).containsExactly(1L, 0L).inOrder()
            assertThat(events.map { it.params.getString("directed_from_error") }).containsExactly("false", "true").inOrder()
            assertThat(events.map { it.params.getString("method") }).containsExactly("WEATHER_API", "WEATHER_API")
        }

    @Test
    fun `feedback and the start and end of onboarding have distinct events`() {
        analytics.logSendFeedback()
        analytics.logViewTutorial(isComplete = false)
        analytics.logViewTutorial(isComplete = true)

        assertThat(events.map { it.name }).containsExactly("wa_send_app_feedback", "tutorial_begin", "tutorial_complete").inOrder()
    }

    data class LoggedEvent(
        val name: String,
        val params: Bundle,
    )

    @Implements(value = FirebaseAnalytics::class, isInAndroidSdk = false)
    class RecordingFirebaseAnalytics {
        val events = mutableListOf<LoggedEvent>()

        @Implementation
        fun logEvent(
            name: String,
            params: Bundle?,
        ) {
            events += LoggedEvent(name, params ?: Bundle.EMPTY)
        }
    }
}
