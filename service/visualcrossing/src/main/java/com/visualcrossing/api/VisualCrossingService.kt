package com.visualcrossing.api

import com.slack.eithernet.ApiResult
import com.visualcrossing.api.model.TimelineWeatherResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit service interface for Visual Crossing Timeline Weather API.
 * - https://www.visualcrossing.com/resources/documentation/weather-api/timeline-weather-api/
 */
interface VisualCrossingService {
    companion object {
        /**
         * Visual Crossing returns 401 for an invalid API key.
         */
        const val ERROR_HTTP_UNAUTHORIZED = 401

        /**
         * Visual Crossing returns 429 when the account exceeds its daily or rate limit.
         */
        const val ERROR_HTTP_TOO_MANY_REQUESTS = 429

        const val DEFAULT_UNIT_GROUP = "metric"
        const val DEFAULT_INCLUDE = "hours"
        const val DEFAULT_CONTENT_TYPE = "json"
        const val DEFAULT_ELEMENTS = "datetime,datetimeEpoch,precip,snow,preciptype"
    }

    /**
     * Fetches the weather forecast for the next 2 days (today + 2 days) including hourly data.
     *
     * @param location Latitude and longitude formatted as `"lat,lon"`.
     * @param apiKey Visual Crossing API key.
     * @param unitGroup Unit system (`metric` returns `precip` in mm and `snow` in cm).
     * @param include Data sections to include in the response.
     * @param contentType Response format (`json`).
     * @param elements Comma-separated list of fields to return to reduce payload size.
     */
    @GET("VisualCrossingWebServices/rest/services/timeline/{location}/today/next2days")
    suspend fun getForecastWeather(
        @Path("location") location: String,
        @Query("key") apiKey: String,
        @Query("unitGroup") unitGroup: String = DEFAULT_UNIT_GROUP,
        @Query("include") include: String = DEFAULT_INCLUDE,
        @Query("contentType") contentType: String = DEFAULT_CONTENT_TYPE,
        @Query("elements") elements: String = DEFAULT_ELEMENTS,
    ): ApiResult<TimelineWeatherResponse, Unit>
}
