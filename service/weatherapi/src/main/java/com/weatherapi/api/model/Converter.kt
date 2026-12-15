package com.weatherapi.api.model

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

internal fun ForecastWeatherResponse.toForecastData(clock: Clock): AppForecastData {
    // Get current time millis in current time zone
    val currentTimeMillis = getCurrentTimeMillis(clock)
    val currentTimeSeconds = currentTimeMillis / 1000

    val hourlyPrecipitation =
        forecast.forecastDay.map { it.toHourlyPrecipitation(currentTimeSeconds) }.flatten()
    return AppForecastData(
        latitude = location.lat,
        longitude = location.lon,
        snow = forecast.toSnow(hourlyPrecipitation, currentTimeMillis),
        rain = forecast.toRain(hourlyPrecipitation, currentTimeMillis),
        hourlyPrecipitation = hourlyPrecipitation,
    )
}

private fun ForecastDay.toHourlyPrecipitation(currentTimeSeconds: Long): List<HourlyPrecipitation> =
    this.hour.filter { it.timeEpoch > currentTimeSeconds }.map {
        HourlyPrecipitation(
            // ISO-8601 date-time string.
            isoDateTime =
                Instant
                    .ofEpochSecond(it.timeEpoch)
                    .atZone(ZoneId.systemDefault())
                    .toOffsetDateTime()
                    .toString(),
            rain = it.precipMm,
            snow = it.snowCm.centimetersToMillimeters(),
        )
    }

private fun Forecast.toSnow(
    nextHourlyPrecipitation: List<HourlyPrecipitation>,
    currentTimeMillis: Long,
): Snow {
    val dailyCumulativeSnow = nextHourlyPrecipitation.take(CUMULATIVE_DATA_HOURS_24).sumOf { it.snow }
    val nextDaySnow = nextHourlyPrecipitation.sumOnNextLocalDay(currentTimeMillis) { it.snow }
    return Snow(
        dailyCumulativeSnow = dailyCumulativeSnow,
        nextDaySnow = nextDaySnow,
        weeklyCumulativeSnow = 0.0,
    )
}

private fun Forecast.toRain(
    nextHourlyPrecipitation: List<HourlyPrecipitation>,
    currentTimeMillis: Long,
): Rain {
    val dailyCumulativeRain = nextHourlyPrecipitation.take(CUMULATIVE_DATA_HOURS_24).sumOf { it.rain }
    val nextDayRain = nextHourlyPrecipitation.sumOnNextLocalDay(currentTimeMillis) { it.rain }
    return Rain(
        dailyCumulativeRain = dailyCumulativeRain,
        nextDayRain = nextDayRain,
        weeklyCumulativeRain = 0.0,
    )
}

// Get current time millis in current time zone
private fun getCurrentTimeMillis(clock: Clock): Long =
    Instant
        .now(clock)
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
