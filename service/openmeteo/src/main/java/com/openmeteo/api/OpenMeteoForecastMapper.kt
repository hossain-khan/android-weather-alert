package com.openmeteo.api

import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.CUMULATIVE_DATA_HOURS_24
import dev.hossain.weatheralert.datamodel.HourlyPrecipitation
import dev.hossain.weatheralert.datamodel.Rain
import dev.hossain.weatheralert.datamodel.Snow
import dev.hossain.weatheralert.datamodel.centimetersToMillimeters
import dev.hossain.weatheralert.datamodel.sumOnNextLocalDay
import java.time.Instant
import java.time.ZoneId

/**
 * Provider-neutral hourly value extracted from the Open-Meteo response.
 * `snowfallCm` is in centimetres, `rainMm` is in millimetres.
 */
internal data class OpenMeteoHourlyValue(
    val timeMillis: Long,
    val snowfallCm: Double,
    val rainMm: Double,
)

/**
 * Builds the canonical [AppForecastData] from Open-Meteo values.
 *
 * - Snowfall (cm) is converted to millimetres; rain is already millimetres and is not scaled.
 * - `dailyCumulative*` sums the next 24 future hourly values.
 * - `nextDay*` sums the next device-local calendar day from the same hourly series, matching
 *   every other provider (provider-specific daily boundaries are not used).
 * - Every future hourly value is exposed in [AppForecastData.hourlyPrecipitation], including rain.
 */
internal fun buildOpenMeteoForecastData(
    latitude: Double,
    longitude: Double,
    currentTimeMillis: Long,
    hourly: List<OpenMeteoHourlyValue>,
): AppForecastData {
    val futureHours =
        hourly
            .filter { it.timeMillis > currentTimeMillis }
            .sortedBy { it.timeMillis }
    val next24Hours = futureHours.take(CUMULATIVE_DATA_HOURS_24)
    val hourlyPrecipitation =
        futureHours.map {
            HourlyPrecipitation(
                isoDateTime =
                    Instant
                        .ofEpochMilli(it.timeMillis)
                        .atZone(ZoneId.systemDefault())
                        .toOffsetDateTime()
                        .toString(),
                snow = it.snowfallCm.centimetersToMillimeters(),
                rain = it.rainMm,
            )
        }

    return AppForecastData(
        latitude = latitude,
        longitude = longitude,
        snow =
            Snow(
                dailyCumulativeSnow = next24Hours.sumOf { it.snowfallCm }.centimetersToMillimeters(),
                nextDaySnow = hourlyPrecipitation.sumOnNextLocalDay(currentTimeMillis) { it.snow },
                weeklyCumulativeSnow = 0.0,
            ),
        rain =
            Rain(
                dailyCumulativeRain = next24Hours.sumOf { it.rainMm },
                nextDayRain = hourlyPrecipitation.sumOnNextLocalDay(currentTimeMillis) { it.rain },
                weeklyCumulativeRain = 0.0,
            ),
        hourlyPrecipitation = hourlyPrecipitation,
    )
}
