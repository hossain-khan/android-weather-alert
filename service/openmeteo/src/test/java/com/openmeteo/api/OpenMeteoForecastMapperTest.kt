package com.openmeteo.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

/**
 * Verifies the provider-neutral Open-Meteo conversion contract:
 * snow is converted from centimetres to millimetres, rain is kept in millimetres,
 * and `nextDay*` uses the second daily entry.
 */
class OpenMeteoForecastMapperTest {
    private val now = Instant.parse("2025-01-15T00:00:00Z").toEpochMilli()
    private val oneHourMillis = 3_600_000L

    @Test
    fun `converts snowfall to millimetres and rain without scaling`() {
        val hourly =
            (0 until 48).map { index ->
                OpenMeteoHourlyValue(
                    timeMillis = now + (index + 1) * oneHourMillis,
                    snowfallCm = if (index < 24) 1.0 else 2.0,
                    rainMm = if (index < 24) 0.5 else 1.0,
                )
            }
        val daily =
            listOf(
                OpenMeteoDailyValue(snowfallSumCm = 10.0, rainSumMm = 5.0),
                OpenMeteoDailyValue(snowfallSumCm = 4.0, rainSumMm = 3.0),
                OpenMeteoDailyValue(snowfallSumCm = 0.0, rainSumMm = 0.0),
            )

        val result =
            buildOpenMeteoForecastData(
                latitude = 49.59,
                longitude = -75.17,
                currentTimeMillis = now,
                hourly = hourly,
                daily = daily,
            )

        // 24 hours × 1.0 cm = 24 cm = 240 mm
        assertThat(result.snow.dailyCumulativeSnow).isEqualTo(240.0)
        // Tomorrow's daily snowfall: 4 cm = 40 mm
        assertThat(result.snow.nextDaySnow).isEqualTo(40.0)
        // 24 hours × 0.5 mm = 12 mm (no accidental ×10)
        assertThat(result.rain.dailyCumulativeRain).isEqualTo(12.0)
        // Tomorrow's daily rain is already millimetres
        assertThat(result.rain.nextDayRain).isEqualTo(3.0)

        assertThat(result.hourlyPrecipitation).hasSize(48)
        assertThat(result.hourlyPrecipitation.first().snow).isEqualTo(10.0)
        assertThat(result.hourlyPrecipitation.first().rain).isEqualTo(0.5)
    }

    @Test
    fun `handles missing daily values and empty hourly data`() {
        val result =
            buildOpenMeteoForecastData(
                latitude = 0.0,
                longitude = 0.0,
                currentTimeMillis = now,
                hourly = emptyList(),
                daily = emptyList(),
            )

        assertThat(result.snow.dailyCumulativeSnow).isEqualTo(0.0)
        assertThat(result.snow.nextDaySnow).isEqualTo(0.0)
        assertThat(result.rain.dailyCumulativeRain).isEqualTo(0.0)
        assertThat(result.rain.nextDayRain).isEqualTo(0.0)
        assertThat(result.hourlyPrecipitation).isEmpty()
    }
}
