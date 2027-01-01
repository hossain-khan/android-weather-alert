package com.visualcrossing.api.model

import com.squareup.moshi.JsonClass
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherApiServiceResponse
import java.time.Clock

/**
 * Root response for Visual Crossing Timeline Weather API request.
 */
@JsonClass(generateAdapter = true)
data class TimelineWeatherResponse(
    val latitude: Double,
    val longitude: Double,
    val resolvedAddress: String? = null,
    val address: String? = null,
    val timezone: String? = null,
    val tzoffset: Double? = null,
    val days: List<DayForecast> = emptyList(),
) : WeatherApiServiceResponse {
    override fun convertToForecastData(clock: Clock): AppForecastData = this.toForecastData(clock)
}

@JsonClass(generateAdapter = true)
data class DayForecast(
    val datetime: String,
    val datetimeEpoch: Long,
    val precip: Double? = null,
    val snow: Double? = null,
    val preciptype: List<String>? = null,
    val hours: List<HourForecast> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class HourForecast(
    val datetime: String,
    val datetimeEpoch: Long,
    /** Total liquid precipitation in millimetres (when `unitGroup=metric`). */
    val precip: Double? = null,
    /** Snowfall depth in centimetres (when `unitGroup=metric`). */
    val snow: Double? = null,
    /** Precipitation types such as `"rain"`, `"snow"`, `"freezingrain"`, `"ice"`. */
    val preciptype: List<String>? = null,
)
