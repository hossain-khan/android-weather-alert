package dev.hossain.weatheralert.simulation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.R
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SimulatedResponseInterceptorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val client =
        OkHttpClient
            .Builder()
            .addInterceptor(SimulatedResponseInterceptor(context))
            .build()

    @Test
    fun `supported providers return the bundled forecast before reaching the network`() {
        val expected =
            context.resources
                .openRawResource(R.raw.simulated_forecast_response)
                .bufferedReader()
                .use { it.readText() }
        val offlineClient =
            client
                .newBuilder()
                .dns { error("Simulated provider attempted DNS for $it") }
                .build()

        for (host in listOf("api.openweathermap.org", "api.tomorrow.io", "api.weatherapi.com")) {
            val request = Request.Builder().url("https://$host/forecast").build()
            offlineClient.newCall(request).execute().use { response ->
                assertThat(response.code).isEqualTo(200)
                assertThat(response.body.contentType().toString())
                    .contains("application/json")
                assertThat(response.body.string()).isEqualTo(expected)
            }
        }
    }

    @Test
    fun `unrecognized hosts receive the original server response`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503).setBody("Provider unavailable"))
            val request = Request.Builder().url(server.url("/forecast")).build()

            client.newCall(request).execute().use { response ->
                assertThat(response.code).isEqualTo(503)
                assertThat(response.body.string()).isEqualTo("Provider unavailable")
            }
            assertThat(server.requestCount).isEqualTo(1)
        }
    }
}
