package org.openweathermap.api

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import org.junit.Test
import org.openweathermap.api.model.WeatherForecast

class WeatherForecastJsonTest {
    private val moshi = Moshi.Builder().build()

    @Test
    fun `forecast JSON round trip preserves provider data`() {
        val json =
            checkNotNull(javaClass.getResourceAsStream("/open-weather-hourly-snow-oshawa.json"))
                .bufferedReader()
                .use { it.readText() }
        val adapter = moshi.adapter(WeatherForecast::class.java)
        val forecast = checkNotNull(adapter.fromJson(json))

        assertThat(adapter.fromJson(adapter.toJson(forecast))).isEqualTo(forecast)
    }
}
