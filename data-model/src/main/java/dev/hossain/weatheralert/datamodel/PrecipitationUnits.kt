package dev.hossain.weatheralert.datamodel

import java.time.OffsetDateTime

/**
 * Precipitation is stored in millimetres throughout [AppForecastData].
 *
 * Providers that report snow in centimetres must convert their values with
 * [centimetersToMillimeters] before building [Snow], [HourlyPrecipitation] or
 * [AppForecastData].
 */
const val MILLIMETERS_PER_CENTIMETER: Double = 10.0

/**
 * Converts a provider value in centimetres to the canonical millimetres used by the app.
 */
fun Double.centimetersToMillimeters(): Double = this * MILLIMETERS_PER_CENTIMETER

/**
 * Sums [selector] over the next device-local calendar day (tomorrow) from an hourly series.
 *
 * Every provider converter normalizes [HourlyPrecipitation.isoDateTime] to the device timezone
 * before this is called, so provider-specific daily boundaries cannot shift the next-day result.
 */
fun List<HourlyPrecipitation>.sumOnNextLocalDay(selector: (HourlyPrecipitation) -> Double): Double {
    if (isEmpty()) return 0.0
    val byLocalDate = groupBy { OffsetDateTime.parse(it.isoDateTime).toLocalDate() }.toSortedMap()
    val nextDay = byLocalDate.keys.elementAtOrNull(1) ?: return 0.0
    return byLocalDate.getValue(nextDay).sumOf(selector)
}
