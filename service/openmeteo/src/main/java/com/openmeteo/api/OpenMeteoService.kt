package com.openmeteo.api

import com.openmeteo.api.OpenMeteo.Contexts
import com.openmeteo.api.common.Response
import com.openmeteo.api.common.time.Timezone
import com.openmeteo.api.common.units.PrecipitationUnit
import com.openmeteo.api.common.units.TemperatureUnit
import com.openmeteo.api.model.OpenMeteoForecastResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Service to interact with OpenMeteo API.
 *
 * - https://open-meteo.com/en/features
 * - https://open-meteo.com/en/docs to try API.
 */
interface OpenMeteoService {
    suspend fun getWeatherForecast(
        latitude: Float,
        longitude: Float,
    ): OpenMeteoForecastResponse
}

class OpenMeteoServiceImpl constructor() : OpenMeteoService {
    @OptIn(Response.ExperimentalGluedUnitTimeStepValues::class)
    override suspend fun getWeatherForecast(
        latitude: Float,
        longitude: Float,
    ): OpenMeteoForecastResponse =
        withContext(Dispatchers.IO) {
            val om =
                OpenMeteo(
                    latitude = latitude,
                    longitude = longitude,
                    apikey = null,
                    contexts = Contexts(),
                )

            val forecast: Forecast.Response =
                om
                    .forecast {
                        hourly =
                            Forecast.Hourly {
                                listOf(snowfall, snowDepth, rain)
                            }
                        daily =
                            Forecast.Daily {
                                listOf(snowfallSum, rainSum)
                            }
                        forecastDays = 3
                        temperatureUnit = TemperatureUnit.Celsius
                        precipitationUnit = PrecipitationUnit.Millimeters
                        timezone = Timezone.auto
                    }.getOrThrow()

            val hourlyValues = forecast.toHourlyValues()
            val dailyValues = forecast.toDailyValues()

            OpenMeteoForecastResponse(
                appForecastData =
                    buildOpenMeteoForecastData(
                        latitude = latitude.toDouble(),
                        longitude = longitude.toDouble(),
                        currentTimeMillis = System.currentTimeMillis(),
                        hourly = hourlyValues,
                        daily = dailyValues,
                    ),
            )
        }
}

@OptIn(Response.ExperimentalGluedUnitTimeStepValues::class)
private fun Forecast.Response.toHourlyValues(): List<OpenMeteoHourlyValue> =
    Forecast.Hourly.run {
        val snowfallValues = hourly.getValue(snowfall).values
        val rainValues = hourly.getValue(rain).values
        (snowfallValues.keys + rainValues.keys)
            .sortedBy { it.time }
            .map { time ->
                OpenMeteoHourlyValue(
                    timeMillis = time.time,
                    snowfallCm = snowfallValues[time] ?: 0.0,
                    rainMm = rainValues[time] ?: 0.0,
                )
            }
    }

@OptIn(Response.ExperimentalGluedUnitTimeStepValues::class)
private fun Forecast.Response.toDailyValues(): List<OpenMeteoDailyValue> =
    Forecast.Daily.run {
        val dailySnowfallValues =
            daily
                .getValue(snowfallSum)
                .values
                .entries
                .sortedBy { it.key.time }
                .map { it.value ?: 0.0 }
        val dailyRainValues =
            daily
                .getValue(rainSum)
                .values
                .entries
                .sortedBy { it.key.time }
                .map { it.value ?: 0.0 }
        dailySnowfallValues.mapIndexed { index, snowfallCm ->
            OpenMeteoDailyValue(
                snowfallSumCm = snowfallCm,
                rainSumMm = dailyRainValues.getOrElse(index) { 0.0 },
            )
        }
    }
