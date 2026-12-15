package dev.hossain.weatheralert.datamodel

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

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
 * Sums [selector] over tomorrow (the device-local calendar day after [currentTimeMillis]).
 *
 * Every provider converter normalizes [HourlyPrecipitation.isoDateTime] to the device timezone
 * before this is called, so provider-specific daily boundaries cannot shift the next-day result.
 * The reference instant is explicit so a forecast that begins after midnight still selects the
 * actual tomorrow, not the second date present in the data.
 */
fun List<HourlyPrecipitation>.sumOnNextLocalDay(
    currentTimeMillis: Long,
    selector: (HourlyPrecipitation) -> Double,
): Double {
    val tomorrow =
        Instant
            .ofEpochMilli(currentTimeMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .plusDays(1)
    return sumOf { item ->
        if (OffsetDateTime.parse(item.isoDateTime).toLocalDate() == tomorrow) selector(item) else 0.0
    }
}
