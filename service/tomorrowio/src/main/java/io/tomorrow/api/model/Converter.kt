package io.tomorrow.api.model

import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.CUMULATIVE_DATA_HOURS_24
import dev.hossain.weatheralert.datamodel.HourlyPrecipitation
import dev.hossain.weatheralert.datamodel.Rain
import dev.hossain.weatheralert.datamodel.Snow
import dev.hossain.weatheralert.datamodel.centimetersToMillimeters
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Extension function to convert a WeatherResponse object to an AppForecastData object.
 *
 * Tomorrow.io reports snow accumulation in centimetres, so snow is converted to the canonical
 * millimetres. The daily `snowAccumulation` value is not aggregated by the API, so `nextDay*`
 * is computed by summing the hourly values belonging to the next forecast day.
 *
 * @receiver WeatherResponse The WeatherResponse object to be converted.
 * @return AppForecastData The converted AppForecastData object.
 */
internal fun WeatherResponse.toForecastData(): AppForecastData =
    AppForecastData(
        latitude = location.latitude,
        longitude = location.longitude,
        snow =
            Snow(
                dailyCumulativeSnow =
                    timelines.hourly
                        .take(CUMULATIVE_DATA_HOURS_24)
                        .sumOf { it.values.snowAccumulation ?: 0.0 }
                        .centimetersToMillimeters(),
                nextDaySnow =
                    timelines.hourly
                        .sumForNextForecastDay { it.values.snowAccumulation }
                        .centimetersToMillimeters(),
                weeklyCumulativeSnow = 0.0,
            ),
        rain =
            Rain(
                dailyCumulativeRain =
                    timelines.hourly
                        .take(CUMULATIVE_DATA_HOURS_24)
                        .sumOf { it.values.rainAccumulation ?: 0.0 },
                nextDayRain =
                    timelines.hourly
                        .sumForNextForecastDay { it.values.rainAccumulation },
                weeklyCumulativeRain = 0.0,
            ),
        hourlyPrecipitation = timelines.hourly.map { it.toHourlyPrecipitation() },
    )

/**
 * Sums [selector] over the next forecast day (the second local calendar date in the timeline).
 *
 * This avoids the API's non-aggregated daily `snowAccumulation` field and is deterministic
 * relative to the forecast rather than the test/device clock.
 */
private fun List<TimelineData>.sumForNextForecastDay(selector: (TimelineData) -> Double?): Double {
    val byLocalDate: Map<LocalDate, List<TimelineData>> =
        groupBy { it.toLocalDateTime().toLocalDate() }.toSortedMap()
    val nextDay = byLocalDate.keys.elementAtOrNull(1) ?: return 0.0
    return byLocalDate.getValue(nextDay).sumOf { selector(it) ?: 0.0 }
}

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
