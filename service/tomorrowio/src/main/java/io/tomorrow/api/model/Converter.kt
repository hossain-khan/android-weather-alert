package io.tomorrow.api.model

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
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Extension function to convert a WeatherResponse object to an AppForecastData object.
 *
 * Tomorrow.io reports snow accumulation in centimetres, so snow is converted to the canonical
 * millimetres. The daily `snowAccumulation` value is not aggregated by the API, so `nextDay*`
 * is summed from the device-local hourly series relative to [clock].
 *
 * @receiver WeatherResponse The WeatherResponse object to be converted.
 * @return AppForecastData The converted AppForecastData object.
 */
internal fun WeatherResponse.toForecastData(clock: Clock): AppForecastData {
    val hourlyPrecipitation = timelines.hourly.map { it.toHourlyPrecipitation() }
    return AppForecastData(
        latitude = location.latitude,
        longitude = location.longitude,
        snow =
            Snow(
                dailyCumulativeSnow =
                    timelines.hourly
                        .filter { it.toProviderInstant().isAfter(clock.instant()) }
                        .take(CUMULATIVE_DATA_HOURS_24)
                        .sumOf { it.values.snowAccumulation ?: 0.0 }
                        .centimetersToMillimeters(),
                nextDaySnow = hourlyPrecipitation.sumOnNextLocalDay(clock.millis()) { it.snow },
                weeklyCumulativeSnow = 0.0,
            ),
        rain =
            Rain(
                dailyCumulativeRain =
                    timelines.hourly
                        .filter { it.toProviderInstant().isAfter(clock.instant()) }
                        .take(CUMULATIVE_DATA_HOURS_24)
                        .sumOf { it.values.rainAccumulation ?: 0.0 },
                nextDayRain = hourlyPrecipitation.sumOnNextLocalDay(clock.millis()) { it.rain },
                weeklyCumulativeRain = 0.0,
            ),
        hourlyPrecipitation = hourlyPrecipitation,
    )
}

private fun TimelineData.toProviderInstant(): Instant =
    ZonedDateTime
        .parse(time, DateTimeFormatter.ISO_DATE_TIME)
        .toInstant()

private fun TimelineData.toLocalDateTime(): ZonedDateTime =
    ZonedDateTime
        .parse(time, DateTimeFormatter.ISO_DATE_TIME)
        .withZoneSameInstant(ZoneId.systemDefault())

private fun TimelineData.toHourlyPrecipitation(): HourlyPrecipitation {
    val localDateTime = toLocalDateTime()
    return HourlyPrecipitation(
        isoDateTime = localDateTime.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        snow = (values.snowAccumulation ?: 0.0).centimetersToMillimeters(),
        rain = values.rainAccumulation ?: 0.0,
    )
}
