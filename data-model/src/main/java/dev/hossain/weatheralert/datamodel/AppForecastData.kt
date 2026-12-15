package dev.hossain.weatheralert.datamodel

/**
 * Contains minimum data required for weather alert app.
 * This data is cached in app database for offline use.
 *
 * ## Precipitation contract
 *
 * - All snow and rain values are in **millimetres**.
 * - `dailyCumulative*` is the precipitation expected in the **next 24 hours** (sum of hourly values).
 * - `nextDay*` is the precipitation expected on the **next device-local calendar day** (tomorrow),
 *   computed from the same hourly series for every provider so daily boundaries cannot shift it.
 * - [hourlyPrecipitation] uses the same canonical units as the totals.
 *
 * Providers that report centimetres must convert using
 * [dev.hossain.weatheralert.datamodel.centimetersToMillimeters].
 */
data class AppForecastData(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val snow: Snow = Snow(),
    val rain: Rain = Rain(),
    val hourlyPrecipitation: List<HourlyPrecipitation>,
)

data class Snow(
    /** Snow expected in the next 24 hours, in millimetres. */
    val dailyCumulativeSnow: Double = 0.0,
    /** Snow expected on the next forecast day (tomorrow), in millimetres. */
    val nextDaySnow: Double = 0.0,
    /**
     * Weekly cumulative snowfall in millimeters.
     * NOTE: This data is not used in the app yet.
     */
    val weeklyCumulativeSnow: Double = 0.0,
)

data class Rain(
    /** Rain expected in the next 24 hours, in millimetres. */
    val dailyCumulativeRain: Double = 0.0,
    /** Rain expected on the next forecast day (tomorrow), in millimetres. */
    val nextDayRain: Double = 0.0,
    /**
     * Weekly cumulative rainfall in millimeters.
     * NOTE: This data is not used in the app yet.
     */
    val weeklyCumulativeRain: Double = 0.0,
)
