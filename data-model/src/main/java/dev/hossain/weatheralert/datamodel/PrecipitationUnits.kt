package dev.hossain.weatheralert.datamodel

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
