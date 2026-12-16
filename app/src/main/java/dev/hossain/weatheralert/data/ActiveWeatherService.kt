package dev.hossain.weatheralert.data

import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first

/**
 * Interface for providing the active weather service based on user preference.
 */
interface ActiveWeatherService {
    suspend fun selectedService(): WeatherForecastService
}

/**
 * Implementation of the [ActiveWeatherService] interface.
 * This class provides the selected weather service based on user preference.
 */
@ContributesBinding(AppScope::class)
@Inject
class ActiveWeatherServiceImpl(
    private val preferencesManager: PreferencesManager,
) : ActiveWeatherService {
    override suspend fun selectedService(): WeatherForecastService = preferencesManager.preferredWeatherForecastService.first()
}
