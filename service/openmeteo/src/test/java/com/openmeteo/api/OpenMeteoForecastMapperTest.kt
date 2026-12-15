package com.openmeteo.api

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/**
 * Verifies the provider-neutral Open-Meteo conversion contract:
 * snow is converted from centimetres to millimetres, rain is kept in millimetres,
 * and `nextDay*` uses the next device-local calendar day.
 */
class OpenMeteoForecastMapperTest {
    private val originalTimeZone = TimeZone.getDefault()

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun `converts snowfall to millimetres and rain without scaling`() {
        // One hour before local midnight, so the 48 future hours split cleanly into two dates.
        val now = Instant.parse("2025-01-14T23:00:00Z").toEpochMilli()
        val oneHourMillis = 3_600_000L
        val hourly =
            (0 until 48).map { index ->
                OpenMeteoHourlyValue(
                    timeMillis = now + (index + 1) * oneHourMillis,
                    snowfallCm = if (index < 24) 1.0 else 2.0,
                    rainMm = if (index < 24) 0.5 else 1.0,
                )
            }

        val result =
            buildOpenMeteoForecastData(
                latitude = 49.59,
                longitude = -75.17,
                currentTimeMillis = now,
                hourly = hourly,
            )

        // 24 hours × 1.0 cm = 24 cm = 240 mm
        assertThat(result.snow.dailyCumulativeSnow).isEqualTo(240.0)
        // Tomorrow (Jan 15): 24 hours × 1.0 cm = 24 cm = 240 mm
        assertThat(result.snow.nextDaySnow).isEqualTo(240.0)
        // 24 hours × 0.5 mm = 12 mm (no accidental ×10)
        assertThat(result.rain.dailyCumulativeRain).isEqualTo(12.0)
        // Tomorrow (Jan 15): 24 hours × 0.5 mm = 12 mm
        assertThat(result.rain.nextDayRain).isEqualTo(12.0)

        assertThat(result.hourlyPrecipitation).hasSize(48)
        assertThat(result.hourlyPrecipitation.first().snow).isEqualTo(10.0)
        assertThat(result.hourlyPrecipitation.first().rain).isEqualTo(0.5)
    }

    @Test
    fun `handles empty hourly data`() {
        val result =
            buildOpenMeteoForecastData(
                latitude = 0.0,
                longitude = 0.0,
                currentTimeMillis = Instant.parse("2025-01-14T23:00:00Z").toEpochMilli(),
                hourly = emptyList(),
            )

        assertThat(result.snow.dailyCumulativeSnow).isEqualTo(0.0)
        assertThat(result.snow.nextDaySnow).isEqualTo(0.0)
        assertThat(result.rain.dailyCumulativeRain).isEqualTo(0.0)
        assertThat(result.rain.nextDayRain).isEqualTo(0.0)
        assertThat(result.hourlyPrecipitation).isEmpty()
    }
}
