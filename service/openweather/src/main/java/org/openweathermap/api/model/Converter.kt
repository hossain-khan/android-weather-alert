package org.openweathermap.api.model

import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.CUMULATIVE_DATA_HOURS_24
import dev.hossain.weatheralert.datamodel.HourlyPrecipitation
import dev.hossain.weatheralert.datamodel.Rain
import dev.hossain.weatheralert.datamodel.Snow
import dev.hossain.weatheralert.datamodel.sumOnNextLocalDay
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * Extension function to convert a WeatherForecast object to an AppForecastData object.
 *
 * OpenWeather metric units already report rain/snow in millimetres, so no conversion is applied.
 * `nextDay*` is summed from the device-local hourly series relative to [clock] so it stays
 * consistent with the other providers (provider daily boundaries are not used).
 *
 * @receiver WeatherForecast The WeatherForecast object to be converted.
 * @return AppForecastData The converted AppForecastData object.
 */
internal fun WeatherForecast.toForecastData(clock: Clock): AppForecastData {
    val hourlyPrecipitation = hourly.map { it.toHourlyPrecipitation() }
    return AppForecastData(
        latitude = lat,
        longitude = lon,
        snow =
            Snow(
                dailyCumulativeSnow =
                    hourly
                        .filter { Instant.ofEpochSecond(it.date).isAfter(clock.instant()) }
                        .take(CUMULATIVE_DATA_HOURS_24)
                        .sumOf { it.snow?.snowVolumeInAnHour ?: 0.0 },
                nextDaySnow = hourlyPrecipitation.sumOnNextLocalDay(clock.millis()) { it.snow },
                weeklyCumulativeSnow = 0.0,
            ),
        rain =
            Rain(
                dailyCumulativeRain =
                    hourly
                        .filter { Instant.ofEpochSecond(it.date).isAfter(clock.instant()) }
                        .take(CUMULATIVE_DATA_HOURS_24)
                        .sumOf { it.rain?.rainVolumeInAnHour ?: 0.0 },
                nextDayRain = hourlyPrecipitation.sumOnNextLocalDay(clock.millis()) { it.rain },
                weeklyCumulativeRain = 0.0,
            ),
        hourlyPrecipitation = hourlyPrecipitation,
    )
}

private fun HourlyForecast.toHourlyPrecipitation(): HourlyPrecipitation =
    HourlyPrecipitation(
        // ISO-8601 date-time string.
        isoDateTime =
            Instant
                .ofEpochSecond(date)
                .atZone(ZoneId.systemDefault())
                .toOffsetDateTime()
                .toString(),
        snow = snow?.snowVolumeInAnHour ?: 0.0,
        rain = rain?.rainVolumeInAnHour ?: 0.0,
    )
