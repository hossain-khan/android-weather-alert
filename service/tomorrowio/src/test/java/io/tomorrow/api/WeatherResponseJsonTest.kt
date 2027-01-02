package io.tomorrow.api

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import io.tomorrow.api.model.WeatherResponse
import org.junit.Test

class WeatherResponseJsonTest {
    private val moshi = Moshi.Builder().build()

    @Test
    fun `forecast JSON round trip preserves provider data`() {
        val json =
            checkNotNull(javaClass.getResourceAsStream("/tomorrow-io-boston-forecast-2025-01-10.json"))
                .bufferedReader()
                .use { it.readText() }
        val adapter = moshi.adapter(WeatherResponse::class.java)
        val forecast = checkNotNull(adapter.fromJson(json))

        assertThat(adapter.fromJson(adapter.toJson(forecast))).isEqualTo(forecast)
    }
}
