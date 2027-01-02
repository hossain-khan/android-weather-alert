package dev.hossain.weatheralert.ui.compare

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.screen.Screen
import com.slack.circuit.serialization.CircuitSerializable
import com.slack.circuitx.effects.LaunchedImpressionEffect
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.SnackbarData
import dev.hossain.weatheralert.data.WeatherRepository
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.Rain
import dev.hossain.weatheralert.datamodel.Snow
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityDao
import dev.hossain.weatheralert.ui.addalert.toCitySuggestions
import dev.hossain.weatheralert.ui.addapikey.BringYourOwnApiKeyScreen
import dev.hossain.weatheralert.ui.serviceConfig
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.hossain.weatheralert.util.Analytics
import dev.hossain.weatheralert.util.formatUnit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import timber.log.Timber

/**
 * Screen to compare weather forecasts from all enabled providers side by side for a single city.
 *
 * When navigated with pre-filled city coordinates (e.g. from Alert Details), comparison starts
 * immediately. Otherwise (e.g. from User Settings), the user can pick a saved alert city or
 * search for any city.
 */
@CircuitSerializable(AppScope::class)
data class CompareProvidersScreen(
    val cityId: Long? = null,
    val cityName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
) : Screen {
    sealed interface ProviderForecastResult {
        data object Loading : ProviderForecastResult

        data class Success(
            val forecast: AppForecastData,
        ) : ProviderForecastResult

        data class Error(
            val message: String,
            val canAddApiKey: Boolean,
        ) : ProviderForecastResult
    }

    data class State(
        val selectedCityName: String?,
        val selectedLatitude: Double?,
        val selectedLongitude: Double?,
        val searchQuery: String,
        val savedCities: List<City>,
        val citySuggestions: List<City>,
        val activeService: WeatherForecastService,
        val providerResults: Map<WeatherForecastService, ProviderForecastResult>,
        val isComparing: Boolean,
        val snackbarData: SnackbarData? = null,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data class SearchQueryChanged(
            val query: String,
        ) : Event

        data class CitySelected(
            val city: City,
        ) : Event

        data object ClearSelectedCity : Event

        data object Refresh : Event

        data class RetryProvider(
            val service: WeatherForecastService,
        ) : Event

        data class UseProvider(
            val service: WeatherForecastService,
        ) : Event

        data class AddApiKey(
            val service: WeatherForecastService,
        ) : Event

        data object GoBack : Event
    }
}

@AssistedInject
class CompareProvidersPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        @Assisted private val screen: CompareProvidersScreen,
        private val weatherRepository: WeatherRepository,
        private val preferencesManager: PreferencesManager,
        private val alertDao: AlertDao,
        private val cityDao: CityDao,
        private val analytics: Analytics,
    ) : Presenter<CompareProvidersScreen.State> {
        @Composable
        override fun present(): CompareProvidersScreen.State {
            val scope = rememberCoroutineScope()
            val enabledServices = remember { WeatherForecastService.entries.filter { it.isEnabled } }

            var selectedCityName by remember { mutableStateOf(screen.cityName) }
            var selectedLatitude by remember { mutableStateOf(screen.latitude) }
            var selectedLongitude by remember { mutableStateOf(screen.longitude) }
            var searchQuery by remember { mutableStateOf("") }
            var savedCities by remember { mutableStateOf<List<City>>(emptyList()) }
            var citySuggestions by remember { mutableStateOf<List<City>>(emptyList()) }
            var activeService by remember { mutableStateOf(WeatherForecastService.WEATHER_API) }
            var providerResults by remember {
                mutableStateOf<Map<WeatherForecastService, CompareProvidersScreen.ProviderForecastResult>>(emptyMap())
            }
            var isComparing by remember { mutableStateOf(false) }
            var snackbarData: SnackbarData? by remember { mutableStateOf(null) }
            var comparisonGeneration by remember { mutableIntStateOf(0) }
            var compareJob by remember { mutableStateOf<Job?>(null) }
            val retryJobs = remember { mutableMapOf<WeatherForecastService, Job>() }

            fun cancelActiveRequests() {
                comparisonGeneration++
                compareJob?.cancel()
                compareJob = null
                retryJobs.values.forEach { it.cancel() }
                retryJobs.clear()
            }

            fun fetchProviderResult(
                service: WeatherForecastService,
                latitude: Double,
                longitude: Double,
            ) {
                val generation = comparisonGeneration
                retryJobs.remove(service)?.cancel()
                providerResults =
                    providerResults + (service to CompareProvidersScreen.ProviderForecastResult.Loading)
                val job =
                    scope.launch {
                        try {
                            val result =
                                try {
                                    weatherRepository.getForecastForService(
                                        weatherForecastService = service,
                                        latitude = latitude,
                                        longitude = longitude,
                                    )
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    Timber.e(error, "Unexpected error comparing forecast for %s", service)
                                    ApiResult.unknownFailure(error)
                                }
                            if (generation == comparisonGeneration) {
                                val mapped = mapApiResultToUiResult(service, result)
                                providerResults = providerResults + (service to mapped)
                            }
                        } finally {
                            if (generation == comparisonGeneration) {
                                retryJobs.remove(service)
                            }
                        }
                    }
                retryJobs[service] = job
            }

            fun startComparison(
                latitude: Double,
                longitude: Double,
            ) {
                cancelActiveRequests()
                val generation = comparisonGeneration
                isComparing = true
                providerResults =
                    enabledServices.associateWith { CompareProvidersScreen.ProviderForecastResult.Loading }
                compareJob =
                    scope.launch {
                        try {
                            supervisorScope {
                                enabledServices
                                    .map { service ->
                                        async {
                                            val result =
                                                try {
                                                    weatherRepository.getForecastForService(
                                                        weatherForecastService = service,
                                                        latitude = latitude,
                                                        longitude = longitude,
                                                    )
                                                } catch (error: CancellationException) {
                                                    throw error
                                                } catch (error: Exception) {
                                                    Timber.e(error, "Unexpected error comparing forecast for %s", service)
                                                    ApiResult.unknownFailure(error)
                                                }
                                            if (generation == comparisonGeneration) {
                                                providerResults =
                                                    providerResults + (service to mapApiResultToUiResult(service, result))
                                            }
                                        }
                                    }.awaitAll()
                            }
                        } finally {
                            if (generation == comparisonGeneration) {
                                isComparing = false
                            }
                        }
                    }
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(CompareProvidersScreen::class)
            }

            LaunchedEffect(Unit) {
                preferencesManager.preferredWeatherForecastService.collect { service ->
                    activeService = service
                }
            }

            LaunchedEffect(Unit) {
                savedCities =
                    alertDao
                        .getAllAlertsWithCities()
                        .map { it.city }
                        .distinctBy { it.id }
                        .sortedBy { it.cityName }
            }

            LaunchedEffect(Unit) {
                snapshotFlow { searchQuery }
                    .toCitySuggestions(cityDao)
                    .collect { suggestions ->
                        citySuggestions = suggestions
                    }
            }

            LaunchedEffect(screen.latitude, screen.longitude) {
                val lat = screen.latitude
                val lon = screen.longitude
                if (lat != null && lon != null) {
                    startComparison(latitude = lat, longitude = lon)
                }
            }

            return CompareProvidersScreen.State(
                selectedCityName = selectedCityName,
                selectedLatitude = selectedLatitude,
                selectedLongitude = selectedLongitude,
                searchQuery = searchQuery,
                savedCities = savedCities,
                citySuggestions = citySuggestions,
                activeService = activeService,
                providerResults = providerResults,
                isComparing = isComparing,
                snackbarData = snackbarData,
            ) { event ->
                when (event) {
                    is CompareProvidersScreen.Event.SearchQueryChanged -> {
                        searchQuery = event.query
                    }

                    is CompareProvidersScreen.Event.CitySelected -> {
                        val city = event.city
                        selectedCityName = formatCityLabel(city)
                        selectedLatitude = city.lat
                        selectedLongitude = city.lng
                        searchQuery = ""
                        citySuggestions = emptyList()
                        startComparison(latitude = city.lat, longitude = city.lng)
                    }

                    CompareProvidersScreen.Event.ClearSelectedCity -> {
                        cancelActiveRequests()
                        isComparing = false
                        selectedCityName = null
                        selectedLatitude = null
                        selectedLongitude = null
                        providerResults = emptyMap()
                    }

                    CompareProvidersScreen.Event.Refresh -> {
                        val lat = selectedLatitude
                        val lon = selectedLongitude
                        if (lat != null && lon != null) {
                            startComparison(latitude = lat, longitude = lon)
                        }
                    }

                    is CompareProvidersScreen.Event.RetryProvider -> {
                        val lat = selectedLatitude
                        val lon = selectedLongitude
                        if (lat != null && lon != null) {
                            fetchProviderResult(
                                service = event.service,
                                latitude = lat,
                                longitude = lon,
                            )
                        }
                    }

                    is CompareProvidersScreen.Event.UseProvider -> {
                        scope.launch {
                            preferencesManager.savePreferredWeatherService(event.service)
                            activeService = event.service
                            snackbarData =
                                SnackbarData(
                                    message = "Switched provider to ${event.service.serviceConfig().serviceName}.",
                                ) {}
                        }
                    }

                    is CompareProvidersScreen.Event.AddApiKey -> {
                        navigator.goTo(
                            BringYourOwnApiKeyScreen(
                                weatherApiService = event.service,
                                isOriginatedFromError = true,
                            ),
                        )
                    }

                    CompareProvidersScreen.Event.GoBack -> {
                        navigator.pop()
                    }
                }
            }
        }

        @CircuitInject(CompareProvidersScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(
                navigator: Navigator,
                screen: CompareProvidersScreen,
            ): CompareProvidersPresenter
        }
    }

private fun mapApiResultToUiResult(
    service: WeatherForecastService,
    result: ApiResult<AppForecastData, Unit>,
): CompareProvidersScreen.ProviderForecastResult =
    when (result) {
        is ApiResult.Success -> {
            CompareProvidersScreen.ProviderForecastResult.Success(forecast = result.value)
        }

        is ApiResult.Failure.HttpFailure -> {
            val message =
                when (result.code) {
                    401, 403 -> "API key rejected or missing."
                    429 -> "Rate limit reached for this provider."
                    else -> "HTTP error (${result.code})."
                }
            CompareProvidersScreen.ProviderForecastResult.Error(
                message = message,
                canAddApiKey = service.requiresApiKey,
            )
        }

        is ApiResult.Failure.NetworkFailure -> {
            CompareProvidersScreen.ProviderForecastResult.Error(
                message = "Network error. Check your connection.",
                canAddApiKey = false,
            )
        }

        is ApiResult.Failure.ApiFailure -> {
            CompareProvidersScreen.ProviderForecastResult.Error(
                message = "Service returned an error response.",
                canAddApiKey = service.requiresApiKey,
            )
        }

        is ApiResult.Failure.UnknownFailure -> {
            CompareProvidersScreen.ProviderForecastResult.Error(
                message = "Unable to load forecast right now.",
                canAddApiKey = service.requiresApiKey,
            )
        }
    }

private fun formatCityLabel(city: City): String =
    if (city.provStateName.isNullOrBlank()) {
        "${city.cityName}, ${city.country}"
    } else {
        "${city.cityName}, ${city.provStateName}, ${city.country}"
    }

@OptIn(ExperimentalMaterial3Api::class)
@CircuitInject(CompareProvidersScreen::class, AppScope::class)
@Composable
fun CompareProvidersScreen(
    state: CompareProvidersScreen.State,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val hasSelectedCity =
        state.selectedCityName != null &&
            state.selectedLatitude != null &&
            state.selectedLongitude != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compare Providers") },
                navigationIcon = {
                    IconButton(
                        onClick = { state.eventSink(CompareProvidersScreen.Event.GoBack) },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Go back",
                        )
                    }
                },
                actions = {
                    if (hasSelectedCity) {
                        IconButton(
                            onClick = { state.eventSink(CompareProvidersScreen.Event.Refresh) },
                            enabled = !state.isComparing,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh provider forecasts",
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPaddingValues ->
        LazyColumn(
            modifier =
                modifier
                    .fillMaxSize()
                    .padding(contentPaddingValues)
                    .consumeWindowInsets(contentPaddingValues)
                    .imePadding()
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!hasSelectedCity) {
                item {
                    CityPickerSection(
                        searchQuery = state.searchQuery,
                        savedCities = state.savedCities,
                        citySuggestions = state.citySuggestions,
                        onSearchQueryChanged = { query ->
                            state.eventSink(CompareProvidersScreen.Event.SearchQueryChanged(query))
                        },
                        onCitySelected = { city ->
                            state.eventSink(CompareProvidersScreen.Event.CitySelected(city))
                        },
                    )
                }
            } else {
                item {
                    SelectedCityHeader(
                        cityName = state.selectedCityName,
                        onChangeCity = {
                            state.eventSink(CompareProvidersScreen.Event.ClearSelectedCity)
                        },
                    )
                }

                item {
                    Text(
                        text = "Forecasts are fetched on demand and do not change saved alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.alpha(0.7f),
                    )
                }

                val enabledServices = WeatherForecastService.entries.filter { it.isEnabled }
                items(
                    items = enabledServices,
                    key = { it.name },
                ) { service ->
                    val result =
                        state.providerResults[service]
                            ?: CompareProvidersScreen.ProviderForecastResult.Loading
                    ProviderComparisonCard(
                        service = service,
                        isActive = service == state.activeService,
                        result = result,
                        onUseProvider = {
                            state.eventSink(CompareProvidersScreen.Event.UseProvider(service))
                        },
                        onRetry = {
                            state.eventSink(CompareProvidersScreen.Event.RetryProvider(service))
                        },
                        onAddApiKey = {
                            state.eventSink(CompareProvidersScreen.Event.AddApiKey(service))
                        },
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    LaunchedEffect(state.snackbarData) {
        val data = state.snackbarData
        if (data != null) {
            val result = snackbarHostState.showSnackbar(data.message, data.actionLabel)
            if (result == SnackbarResult.ActionPerformed) {
                data.action()
            }
        } else {
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CityPickerSection(
    searchQuery: String,
    savedCities: List<City>,
    citySuggestions: List<City>,
    onSearchQueryChanged: (String) -> Unit,
    onCitySelected: (City) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Pick a city to compare forecasts across all available weather providers.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.alpha(0.8f),
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChanged,
            label = { Text("Search city") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (citySuggestions.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(4.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    citySuggestions.forEachIndexed { index, city ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onCitySelected(city) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatCityLabel(city),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (index < citySuggestions.lastIndex) {
                            HorizontalDivider()
                        }
                    }
                }
            }
        } else if (searchQuery.isBlank() && savedCities.isNotEmpty()) {
            Text(
                text = "Your alert cities",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                savedCities.forEach { city ->
                    AssistChip(
                        onClick = { onCitySelected(city) },
                        label = { Text(city.cityName) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectedCityHeader(
    cityName: String,
    onChangeCity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Comparing city",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.alpha(0.75f),
                )
                Text(
                    text = cityName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            TextButton(onClick = onChangeCity) {
                Text("Change")
            }
        }
    }
}

@Composable
private fun ProviderComparisonCard(
    service: WeatherForecastService,
    isActive: Boolean,
    result: CompareProvidersScreen.ProviderForecastResult,
    onUseProvider: () -> Unit,
    onRetry: () -> Unit,
    onAddApiKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val config = service.serviceConfig()

    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isActive) 6.dp else 2.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Image(
                    painter = painterResource(id = config.logoResId),
                    contentDescription = "${config.serviceName} logo",
                    modifier =
                        Modifier.size(
                            width = config.logoWidth,
                            height = config.logoHeight,
                        ),
                )
                if (isActive) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            when (result) {
                CompareProvidersScreen.ProviderForecastResult.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = "Checking forecast...",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.alpha(0.75f),
                        )
                    }
                }

                is CompareProvidersScreen.ProviderForecastResult.Success -> {
                    val forecast = result.forecast
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ForecastMetricColumn(
                            title = "Snowfall",
                            next24h = forecast.snow.dailyCumulativeSnow,
                            tomorrow = forecast.snow.nextDaySnow,
                            modifier = Modifier.weight(1f),
                        )
                        ForecastMetricColumn(
                            title = "Rainfall",
                            next24h = forecast.rain.dailyCumulativeRain,
                            tomorrow = forecast.rain.nextDayRain,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is CompareProvidersScreen.ProviderForecastResult.Error -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = result.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onRetry) {
                                Text("Retry")
                            }
                            if (result.canAddApiKey) {
                                OutlinedButton(onClick = onAddApiKey) {
                                    Text("Add API Key")
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (isActive) {
                    FilledTonalButton(
                        onClick = {},
                        enabled = false,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Active provider")
                    }
                } else {
                    OutlinedButton(onClick = onUseProvider) {
                        Text("Use this provider")
                    }
                }
            }
        }
    }
}

@Composable
private fun ForecastMetricColumn(
    title: String,
    next24h: Double,
    tomorrow: Double,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Next 24H",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.alpha(0.7f),
        )
        Text(
            text = next24h.formatUnit("mm"),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Tomorrow",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.alpha(0.7f),
        )
        Text(
            text = tomorrow.formatUnit("mm"),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
        )
    }
}

@Preview(showBackground = true, name = "City Picker - Light")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, name = "City Picker - Dark")
@Composable
private fun CompareProvidersPickerPreview() {
    WeatherAlertAppTheme {
        CompareProvidersScreen(
            state =
                CompareProvidersScreen.State(
                    selectedCityName = null,
                    selectedLatitude = null,
                    selectedLongitude = null,
                    searchQuery = "",
                    savedCities =
                        listOf(
                            City(
                                id = 1,
                                city = "Toronto",
                                cityName = "Toronto",
                                lat = 43.6532,
                                lng = -79.3832,
                                country = "Canada",
                                iso2 = "CA",
                                iso3 = "CAN",
                                provStateName = "Ontario",
                                capital = "admin",
                                population = 2930000,
                            ),
                            City(
                                id = 2,
                                city = "Vancouver",
                                cityName = "Vancouver",
                                lat = 49.2827,
                                lng = -123.1207,
                                country = "Canada",
                                iso2 = "CA",
                                iso3 = "CAN",
                                provStateName = "British Columbia",
                                capital = null,
                                population = 675000,
                            ),
                        ),
                    citySuggestions = emptyList(),
                    activeService = WeatherForecastService.OPEN_WEATHER_MAP,
                    providerResults = emptyMap(),
                    isComparing = false,
                    eventSink = {},
                ),
        )
    }
}

@Preview(showBackground = true, name = "Results - Light")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, name = "Results - Dark")
@Composable
private fun CompareProvidersResultsPreview() {
    WeatherAlertAppTheme {
        CompareProvidersScreen(
            state =
                CompareProvidersScreen.State(
                    selectedCityName = "Toronto, Ontario, Canada",
                    selectedLatitude = 43.6532,
                    selectedLongitude = -79.3832,
                    searchQuery = "",
                    savedCities = emptyList(),
                    citySuggestions = emptyList(),
                    activeService = WeatherForecastService.OPEN_WEATHER_MAP,
                    providerResults =
                        mapOf(
                            WeatherForecastService.OPEN_WEATHER_MAP to
                                CompareProvidersScreen.ProviderForecastResult.Success(
                                    AppForecastData(
                                        latitude = 43.6532,
                                        longitude = -79.3832,
                                        snow = Snow(dailyCumulativeSnow = 2.5, nextDaySnow = 8.0, weeklyCumulativeSnow = 0.0),
                                        rain = Rain(dailyCumulativeRain = 0.0, nextDayRain = 0.4, weeklyCumulativeRain = 0.0),
                                        hourlyPrecipitation = emptyList(),
                                    ),
                                ),
                            WeatherForecastService.TOMORROW_IO to
                                CompareProvidersScreen.ProviderForecastResult.Error(
                                    message = "Rate limit reached for this provider.",
                                    canAddApiKey = true,
                                ),
                            WeatherForecastService.OPEN_METEO to
                                CompareProvidersScreen.ProviderForecastResult.Loading,
                        ),
                    isComparing = true,
                    eventSink = {},
                ),
        )
    }
}
