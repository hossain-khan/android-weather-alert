package com.weatherapi.api

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.weatherapi.api.model.ForecastWeatherResponse
import org.junit.Test

class ForecastWeatherResponseJsonTest {
    private val moshi = Moshi.Builder().build()

    @Test
    fun `forecast JSON round trip preserves provider data`() {
        val json =
            checkNotNull(javaClass.getResourceAsStream("/weatherapi-oshawa-2025-02-12-lots-of-snow.json"))
                .bufferedReader()
                .use { it.readText() }
        val adapter = moshi.adapter(ForecastWeatherResponse::class.java)
        val forecast = checkNotNull(adapter.fromJson(json))

        assertThat(adapter.fromJson(adapter.toJson(forecast))).isEqualTo(forecast)
    }
}
