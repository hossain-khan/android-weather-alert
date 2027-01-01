package com.visualcrossing.api

import com.google.common.truth.Truth.assertThat
import com.visualcrossing.api.model.DayForecast
import com.visualcrossing.api.model.HourForecast
import com.visualcrossing.api.model.TimelineWeatherResponse
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class VisualCrossingResponseConverterTest {
    @Test
    fun `converts pure snow cm to mm without double counting as rain`() {
        val now = Instant.parse("2025-02-05T12:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val response =
            TimelineWeatherResponse(
                latitude = 43.9,
                longitude = -78.8,
                days =
                    listOf(
                        DayForecast(
                            datetime = "2025-02-05",
                            datetimeEpoch = now.epochSecond,
                            hours =
                                listOf(
                                    // Past hour: must be filtered out
                                    HourForecast(
                                        datetime = "11:00:00",
                                        datetimeEpoch = now.minusSeconds(3600).epochSecond,
                                        precip = 10.0,
                                        snow = 5.0,
                                        preciptype = listOf("snow"),
                                    ),
                                    // Future pure snow: snow = 2.0 cm -> 20.0 mm, rain = 0.0 mm
                                    HourForecast(
                                        datetime = "13:00:00",
                                        datetimeEpoch = now.plusSeconds(3600).epochSecond,
                                        precip = 2.0,
                                        snow = 2.0,
                                        preciptype = listOf("snow"),
                                    ),
                                    // Future pure rain: rain = 4.5 mm, snow = 0.0 mm
                                    HourForecast(
                                        datetime = "14:00:00",
                                        datetimeEpoch = now.plusSeconds(7200).epochSecond,
                                        precip = 4.5,
                                        snow = 0.0,
                                        preciptype = listOf("rain"),
                                    ),
                                ),
                        ),
                    ),
            )

        val forecast = response.convertToForecastData(clock)

        assertThat(forecast.hourlyPrecipitation).hasSize(2)
        assertThat(forecast.snow.dailyCumulativeSnow).isWithin(0.001).of(20.0)
        assertThat(forecast.rain.dailyCumulativeRain).isWithin(0.001).of(4.5)
    }

    @Test
    fun `keeps rain and snow for mixed precipitation`() {
        val now = Instant.parse("2025-02-05T12:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val response =
            TimelineWeatherResponse(
                latitude = 43.9,
                longitude = -78.8,
                days =
                    listOf(
                        DayForecast(
                            datetime = "2025-02-05",
                            datetimeEpoch = now.epochSecond,
                            hours =
                                listOf(
                                    HourForecast(
                                        datetime = "13:00:00",
                                        datetimeEpoch = now.plusSeconds(3600).epochSecond,
                                        precip = 3.0,
                                        snow = 1.5,
                                        preciptype = listOf("rain", "snow"),
                                    ),
                                ),
                        ),
                    ),
            )

        val forecast = response.convertToForecastData(clock)

        assertThat(forecast.rain.dailyCumulativeRain).isWithin(0.001).of(3.0)
        assertThat(forecast.snow.dailyCumulativeSnow).isWithin(0.001).of(15.0)
    }

    @Test
    fun `handles null precipitation fields safely`() {
        val now = Instant.parse("2025-02-05T12:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val response =
            TimelineWeatherResponse(
                latitude = 43.9,
                longitude = -78.8,
                days =
                    listOf(
                        DayForecast(
                            datetime = "2025-02-05",
                            datetimeEpoch = now.epochSecond,
                            hours =
                                listOf(
                                    HourForecast(
                                        datetime = "13:00:00",
                                        datetimeEpoch = now.plusSeconds(3600).epochSecond,
                                        precip = null,
                                        snow = null,
                                        preciptype = null,
                                    ),
                                ),
                        ),
                    ),
            )

        val forecast = response.convertToForecastData(clock)

        assertThat(forecast.hourlyPrecipitation).hasSize(1)
        assertThat(forecast.rain.dailyCumulativeRain).isEqualTo(0.0)
        assertThat(forecast.snow.dailyCumulativeSnow).isEqualTo(0.0)
    }
}
