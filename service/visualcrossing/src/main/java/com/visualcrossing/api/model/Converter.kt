package com.visualcrossing.api.model

import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.CUMULATIVE_DATA_HOURS_24
import dev.hossain.weatheralert.datamodel.HourlyPrecipitation
import dev.hossain.weatheralert.datamodel.Rain
import dev.hossain.weatheralert.datamodel.Snow
import dev.hossain.weatheralert.datamodel.centimetersToMillimeters
import dev.hossain.weatheralert.datamodel.sumOnNextLocalDay
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

internal fun TimelineWeatherResponse.toForecastData(clock: Clock): AppForecastData {
    val currentTimeMillis = getCurrentTimeMillis(clock)
    val currentTimeSeconds = currentTimeMillis / 1000

    val hourlyPrecipitation =
        days
            .flatMap { it.hours }
            .filter { it.datetimeEpoch > currentTimeSeconds }
            .map { it.toHourlyPrecipitation() }

    return AppForecastData(
        latitude = latitude,
        longitude = longitude,
        snow = hourlyPrecipitation.toSnow(currentTimeMillis),
        rain = hourlyPrecipitation.toRain(currentTimeMillis),
        hourlyPrecipitation = hourlyPrecipitation,
    )
}

private fun HourForecast.toHourlyPrecipitation(): HourlyPrecipitation {
    val precipMm = (precip ?: 0.0).coerceAtLeast(0.0)
    val snowMm = (snow ?: 0.0).coerceAtLeast(0.0).centimetersToMillimeters()
    val types = preciptype.orEmpty().map { it.lowercase() }
    val isPureSnow = types.contains("snow") && !types.contains("rain") && !types.contains("freezingrain")
    val rainMm = if (isPureSnow) 0.0 else precipMm

    return HourlyPrecipitation(
        isoDateTime =
            Instant
                .ofEpochSecond(datetimeEpoch)
                .atZone(ZoneId.systemDefault())
                .toOffsetDateTime()
                .toString(),
        rain = rainMm,
        snow = snowMm,
    )
}

private fun List<HourlyPrecipitation>.toSnow(currentTimeMillis: Long): Snow =
    Snow(
        dailyCumulativeSnow = take(CUMULATIVE_DATA_HOURS_24).sumOf { it.snow },
        nextDaySnow = sumOnNextLocalDay(currentTimeMillis) { it.snow },
        weeklyCumulativeSnow = 0.0,
    )

private fun List<HourlyPrecipitation>.toRain(currentTimeMillis: Long): Rain =
    Rain(
        dailyCumulativeRain = take(CUMULATIVE_DATA_HOURS_24).sumOf { it.rain },
        nextDayRain = sumOnNextLocalDay(currentTimeMillis) { it.rain },
        weeklyCumulativeRain = 0.0,
    )

private fun getCurrentTimeMillis(clock: Clock): Long =
    Instant
        .now(clock)
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
