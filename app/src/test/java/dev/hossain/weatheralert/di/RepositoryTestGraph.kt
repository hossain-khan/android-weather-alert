package dev.hossain.weatheralert.di

import android.content.Context
import com.openmeteo.api.OpenMeteoService
import com.visualcrossing.api.VisualCrossingService
import com.weatherapi.api.WeatherApiService
import dev.hossain.weatheralert.data.ActiveWeatherService
import dev.hossain.weatheralert.data.ApiKeyProvider
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.util.TimeUtil
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import io.tomorrow.api.TomorrowIoService
import org.openweathermap.api.OpenWeatherService

/**
 * Test graph that wires the production bindings (network, database, services) around a
 * caller-provided [Context].
 *
 * Used by repository-level tests so they exercise the same Metro wiring as production instead of
 * hand-constructing services. The app graph itself needs a [dev.hossain.weatheralert.WeatherAlertApp],
 * which cannot be created in a unit test.
 */
@DependencyGraph(
    scope = AppScope::class,
    bindingContainers = [
        AppBindings::class,
        NetworkBindings::class,
        DatabaseBindings::class,
        WorkerBindings::class,
    ],
)
internal interface RepositoryTestGraph {
    val preferencesManager: PreferencesManager
    val activeWeatherService: ActiveWeatherService
    val apiKeyProvider: ApiKeyProvider
    val timeUtil: TimeUtil

    val openWeatherService: OpenWeatherService
    val tomorrowIoService: TomorrowIoService
    val openMeteoService: OpenMeteoService
    val weatherApiService: WeatherApiService
    val visualCrossingService: VisualCrossingService

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides context: Context,
        ): RepositoryTestGraph
    }
}
