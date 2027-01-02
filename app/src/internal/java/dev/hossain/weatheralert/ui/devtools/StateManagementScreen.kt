package dev.hossain.weatheralert.ui.devtools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import dev.hossain.weatheralert.data.BackgroundCheckFailure
import dev.hossain.weatheralert.data.BackgroundCheckFailureType
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.hossain.weatheralert.util.Analytics
import dev.hossain.weatheralert.work.DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS
import dev.hossain.weatheralert.work.supportedWeatherUpdateInterval
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Developer tool for viewing and editing app preferences, API keys, and cached data.
 */
@CircuitSerializable(AppScope::class)
data object StateManagementScreen : Screen {
    data class State(
        val selectedService: WeatherForecastService = WeatherForecastService.WEATHER_API,
        val updateIntervalHours: Long = DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS,
        val isOnboardingCompleted: Boolean = false,
        val lastCheckTime: Long = 0L,
        val apiKeys: List<ApiKeyStatus> = emptyList(),
        val forecastCount: Int = 0,
        val isNotificationsDisabledSimulated: Boolean = false,
        val lastBackgroundCheckFailure: BackgroundCheckFailure? = null,
        val message: String? = null,
        val messageId: Long = 0L,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data class SelectService(
            val service: WeatherForecastService,
        ) : Event

        data class SelectInterval(
            val hours: Long,
        ) : Event

        data object Refresh : Event

        data object ResetOnboarding : Event

        data object ResetUpdateInterval : Event

        data class SaveApiKey(
            val service: WeatherForecastService,
            val apiKey: String,
        ) : Event

        data class ClearApiKey(
            val service: WeatherForecastService,
        ) : Event

        data object ClearAllApiKeys : Event

        data object ClearAllPreferences : Event

        data object ClearWeatherCache : Event

        data class SetSimulateNotificationsDisabled(
            val simulated: Boolean,
        ) : Event

        data class SimulateBackgroundCheckFailure(
            val type: BackgroundCheckFailureType,
        ) : Event

        data object ClearSimulatedFailure : Event
    }
}

data class ApiKeyStatus(
    val service: WeatherForecastService,
    val label: String,
    val requiresApiKey: Boolean,
    val maskedValue: String,
    val isSet: Boolean,
)

@AssistedInject
class StateManagementPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val preferencesManager: PreferencesManager,
        private val repository: DevToolsRepository,
    ) : Presenter<StateManagementScreen.State> {
        @Composable
        override fun present(): StateManagementScreen.State {
            val scope = rememberCoroutineScope()

            val weatherService by preferencesManager.preferredWeatherForecastService.collectAsState(
                initial = WeatherForecastService.WEATHER_API,
            )
            val updateInterval by preferencesManager.preferredUpdateInterval.collectAsState(
                initial = DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS,
            )
            val isOnboardingCompleted by preferencesManager.isOnboardingCompleted.collectAsState(initial = false)
            val lastCheckTime by preferencesManager.lastWeatherCheckTime.collectAsState(initial = 0L)
            val openWeatherKey by preferencesManager.userApiKey(WeatherForecastService.OPEN_WEATHER_MAP).collectAsState(
                initial = null,
            )
            val tomorrowIoKey by preferencesManager.userApiKey(WeatherForecastService.TOMORROW_IO).collectAsState(
                initial = null,
            )
            val weatherApiKey by preferencesManager.userApiKey(WeatherForecastService.WEATHER_API).collectAsState(
                initial = null,
            )
            val visualCrossingKey by preferencesManager.userApiKey(WeatherForecastService.VISUAL_CROSSING).collectAsState(
                initial = null,
            )
            val isNotificationsDisabledSimulated by preferencesManager.isNotificationsDisabledSimulated.collectAsState(
                initial = false,
            )
            val lastBackgroundCheckFailure by preferencesManager.lastBackgroundCheckFailure.collectAsState(
                initial = null,
            )

            var forecastCount by remember { mutableIntStateOf(0) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageId by remember { mutableLongStateOf(0L) }
            var refreshTrigger by remember { mutableIntStateOf(0) }

            fun postMessage(text: String) {
                message = text
                messageId++
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(StateManagementScreen::class)
                Timber.tag("DevPortal").d("State Management opened")
            }

            LaunchedEffect(refreshTrigger) {
                runCatching { repository.getForecastCount() }
                    .onSuccess { forecastCount = it }
                    .onFailure {
                        Timber.tag("DevPortal").e(it, "Failed to load forecast count")
                        postMessage("Failed to load forecast count: ${it.message}")
                    }
            }

            val apiKeyStatuses =
                listOf(
                    ApiKeyStatus(
                        service = WeatherForecastService.OPEN_WEATHER_MAP,
                        label = weatherServiceDisplayName(WeatherForecastService.OPEN_WEATHER_MAP),
                        requiresApiKey = true,
                        maskedValue = maskApiKey(openWeatherKey ?: ""),
                        isSet = !openWeatherKey.isNullOrBlank(),
                    ),
                    ApiKeyStatus(
                        service = WeatherForecastService.TOMORROW_IO,
                        label = weatherServiceDisplayName(WeatherForecastService.TOMORROW_IO),
                        requiresApiKey = true,
                        maskedValue = maskApiKey(tomorrowIoKey ?: ""),
                        isSet = !tomorrowIoKey.isNullOrBlank(),
                    ),
                    ApiKeyStatus(
                        service = WeatherForecastService.WEATHER_API,
                        label = weatherServiceDisplayName(WeatherForecastService.WEATHER_API),
                        requiresApiKey = true,
                        maskedValue = maskApiKey(weatherApiKey ?: ""),
                        isSet = !weatherApiKey.isNullOrBlank(),
                    ),
                    ApiKeyStatus(
                        service = WeatherForecastService.VISUAL_CROSSING,
                        label = weatherServiceDisplayName(WeatherForecastService.VISUAL_CROSSING),
                        requiresApiKey = true,
                        maskedValue = maskApiKey(visualCrossingKey ?: ""),
                        isSet = !visualCrossingKey.isNullOrBlank(),
                    ),
                )

            return StateManagementScreen.State(
                selectedService = weatherService,
                updateIntervalHours = updateInterval,
                isOnboardingCompleted = isOnboardingCompleted,
                lastCheckTime = lastCheckTime,
                apiKeys = apiKeyStatuses,
                forecastCount = forecastCount,
                isNotificationsDisabledSimulated = isNotificationsDisabledSimulated,
                lastBackgroundCheckFailure = lastBackgroundCheckFailure,
                message = message,
                messageId = messageId,
            ) { event ->
                when (event) {
                    StateManagementScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    is StateManagementScreen.Event.SelectService -> {
                        scope.launch {
                            runCatching { preferencesManager.savePreferredWeatherService(event.service) }
                                .onSuccess {
                                    postMessage("Active weather service set to ${weatherServiceDisplayName(event.service)}")
                                }.onFailure { postMessage("Failed to change weather service: ${it.message}") }
                        }
                    }

                    is StateManagementScreen.Event.SelectInterval -> {
                        scope.launch {
                            runCatching { preferencesManager.savePreferredUpdateInterval(event.hours) }
                                .onSuccess {
                                    postMessage("Update interval set to ${event.hours} hours; WorkManager rescheduled")
                                }.onFailure { postMessage("Failed to change interval: ${it.message}") }
                        }
                    }

                    StateManagementScreen.Event.Refresh -> {
                        refreshTrigger++
                    }

                    StateManagementScreen.Event.ResetOnboarding -> {
                        scope.launch {
                            runCatching { preferencesManager.setOnboardingCompleted(false) }
                                .onSuccess { postMessage("Onboarding reset — will show on next app launch") }
                                .onFailure { postMessage("Failed to reset onboarding: ${it.message}") }
                        }
                    }

                    StateManagementScreen.Event.ResetUpdateInterval -> {
                        scope.launch {
                            runCatching { preferencesManager.savePreferredUpdateInterval(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS) }
                                .onSuccess {
                                    postMessage("Update interval reset to $DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS hours")
                                }.onFailure { postMessage("Failed to reset interval: ${it.message}") }
                        }
                    }

                    is StateManagementScreen.Event.SaveApiKey -> {
                        val trimmed = event.apiKey.trim()
                        if (trimmed.isEmpty()) {
                            postMessage("API key cannot be blank")
                        } else {
                            scope.launch {
                                runCatching { preferencesManager.saveUserApiKey(event.service, trimmed) }
                                    .onSuccess {
                                        postMessage("Saved API key for ${weatherServiceDisplayName(event.service)}")
                                    }.onFailure { postMessage("Failed to save API key: ${it.message}") }
                            }
                        }
                    }

                    is StateManagementScreen.Event.ClearApiKey -> {
                        scope.launch {
                            runCatching { preferencesManager.removeApiKey(event.service) }
                                .onSuccess {
                                    postMessage("Cleared API key for ${weatherServiceDisplayName(event.service)}")
                                }.onFailure { postMessage("Failed to clear API key: ${it.message}") }
                        }
                    }

                    StateManagementScreen.Event.ClearAllApiKeys -> {
                        scope.launch {
                            runCatching { preferencesManager.clearUserApiKeys() }
                                .onSuccess { postMessage("All user API keys cleared") }
                                .onFailure { postMessage("Failed to clear API keys: ${it.message}") }
                        }
                    }

                    StateManagementScreen.Event.ClearAllPreferences -> {
                        scope.launch {
                            runCatching {
                                preferencesManager.setOnboardingCompleted(false)
                                preferencesManager.savePreferredUpdateInterval(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
                                preferencesManager.clearUserApiKeys()
                                preferencesManager.savePreferredWeatherService(WeatherForecastService.WEATHER_API)
                                preferencesManager.saveLastWeatherCheckTime(0L)
                                preferencesManager.clearLastBackgroundCheckFailure()
                                preferencesManager.setSimulateNotificationsDisabled(false)
                            }.onSuccess {
                                Timber.tag("DevPortal").d("Cleared all preferences successfully")
                                postMessage("All preferences reset to defaults")
                                refreshTrigger++
                            }.onFailure {
                                Timber.tag("DevPortal").e(it, "Failed to clear preferences")
                                postMessage("Failed to clear preferences: ${it.message}")
                            }
                        }
                    }

                    StateManagementScreen.Event.ClearWeatherCache -> {
                        scope.launch {
                            runCatching { repository.clearForecastCache() }
                                .onSuccess { count ->
                                    postMessage("Cleared $count cached forecast(s)")
                                    refreshTrigger++
                                }.onFailure { postMessage("Failed to clear cache: ${it.message}") }
                        }
                    }

                    is StateManagementScreen.Event.SetSimulateNotificationsDisabled -> {
                        scope.launch {
                            runCatching { preferencesManager.setSimulateNotificationsDisabled(event.simulated) }
                                .onSuccess {
                                    postMessage(
                                        if (event.simulated) {
                                            "Simulating disabled notifications banner on Home screen"
                                        } else {
                                            "Stopped simulating disabled notifications"
                                        },
                                    )
                                }.onFailure { postMessage("Failed to update simulation: ${it.message}") }
                        }
                    }

                    is StateManagementScreen.Event.SimulateBackgroundCheckFailure -> {
                        scope.launch {
                            val failure =
                                BackgroundCheckFailure(
                                    type = event.type,
                                    serviceName = weatherServiceDisplayName(weatherService),
                                    timestampMillis = System.currentTimeMillis(),
                                    httpCode = if (event.type == BackgroundCheckFailureType.AUTH_OR_QUOTA) 401 else null,
                                )
                            runCatching { preferencesManager.saveLastBackgroundCheckFailure(failure) }
                                .onSuccess {
                                    postMessage("Simulated ${event.type.name} failure banner on Home screen")
                                }.onFailure { postMessage("Failed to simulate failure: ${it.message}") }
                        }
                    }

                    StateManagementScreen.Event.ClearSimulatedFailure -> {
                        scope.launch {
                            runCatching { preferencesManager.clearLastBackgroundCheckFailure() }
                                .onSuccess { postMessage("Cleared background check failure banner") }
                                .onFailure { postMessage("Failed to clear failure: ${it.message}") }
                        }
                    }
                }
            }
        }

        @CircuitInject(StateManagementScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): StateManagementPresenter
        }
    }

private fun weatherServiceDisplayName(service: WeatherForecastService): String =
    when (service) {
        WeatherForecastService.OPEN_WEATHER_MAP -> "OpenWeatherMap"
        WeatherForecastService.TOMORROW_IO -> "Tomorrow.io"
        WeatherForecastService.OPEN_METEO -> "Open-Meteo"
        WeatherForecastService.WEATHER_API -> "WeatherAPI"
        WeatherForecastService.VISUAL_CROSSING -> "Visual Crossing"
    }

private sealed interface PendingConfirmation {
    data object ResetOnboarding : PendingConfirmation

    data object ResetInterval : PendingConfirmation

    data object ClearAllApiKeys : PendingConfirmation

    data object ClearAllPreferences : PendingConfirmation

    data object ClearWeatherCache : PendingConfirmation

    data class ClearApiKey(
        val service: WeatherForecastService,
    ) : PendingConfirmation
}

@CircuitInject(StateManagementScreen::class, AppScope::class)
@Composable
fun StateManagementScreen(
    state: StateManagementScreen.State,
    modifier: Modifier = Modifier,
) {
    DevToolsScaffold(
        title = "State Management",
        message = state.message,
        messageId = state.messageId,
        onBack = { state.eventSink(StateManagementScreen.Event.GoBack) },
        modifier = modifier,
    ) { contentPaddingValues ->
        StateManagementContent(
            state = state,
            modifier =
                Modifier
                    .padding(contentPaddingValues)
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding),
        )
    }
}

@Composable
private fun StateManagementContent(
    state: StateManagementScreen.State,
    modifier: Modifier = Modifier,
) {
    var pendingConfirmation by remember { mutableStateOf<PendingConfirmation?>(null) }
    var editingService by remember { mutableStateOf<WeatherForecastService?>(null) }
    var apiKeyInput by remember { mutableStateOf("") }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PreferencesViewerCard(state = state)

        ConfigurationCard(
            state = state,
            onSelectService = { state.eventSink(StateManagementScreen.Event.SelectService(it)) },
            onSelectInterval = { state.eventSink(StateManagementScreen.Event.SelectInterval(it)) },
        )

        ApiKeysCard(
            state = state,
            onEditClick = { status ->
                apiKeyInput = ""
                editingService = status.service
            },
            onClearClick = { status ->
                pendingConfirmation = PendingConfirmation.ClearApiKey(status.service)
            },
            onClearAllClick = { pendingConfirmation = PendingConfirmation.ClearAllApiKeys },
        )

        CacheManagementCard(
            state = state,
            onClearCacheClick = { pendingConfirmation = PendingConfirmation.ClearWeatherCache },
            onRefresh = { state.eventSink(StateManagementScreen.Event.Refresh) },
        )

        ResetActionsCard(
            onResetOnboarding = { pendingConfirmation = PendingConfirmation.ResetOnboarding },
            onResetInterval = { pendingConfirmation = PendingConfirmation.ResetInterval },
            onClearAllPreferences = { pendingConfirmation = PendingConfirmation.ClearAllPreferences },
        )

        HomeBannerSimulationCard(
            isNotificationsDisabledSimulated = state.isNotificationsDisabledSimulated,
            lastFailure = state.lastBackgroundCheckFailure,
            onToggleNotificationsDisabled = { simulated ->
                state.eventSink(StateManagementScreen.Event.SetSimulateNotificationsDisabled(simulated))
            },
            onSimulateAuthFailure = {
                state.eventSink(
                    StateManagementScreen.Event.SimulateBackgroundCheckFailure(BackgroundCheckFailureType.AUTH_OR_QUOTA),
                )
            },
            onSimulateNetworkFailure = {
                state.eventSink(
                    StateManagementScreen.Event.SimulateBackgroundCheckFailure(BackgroundCheckFailureType.NETWORK_OR_UNKNOWN),
                )
            },
            onClearFailure = {
                state.eventSink(StateManagementScreen.Event.ClearSimulatedFailure)
            },
        )
    }

    val serviceToEdit = editingService
    if (serviceToEdit != null) {
        AlertDialog(
            onDismissRequest = { editingService = null },
            title = { Text("Set API key — ${weatherServiceDisplayName(serviceToEdit)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a new API key. The current key will be replaced.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.eventSink(StateManagementScreen.Event.SaveApiKey(serviceToEdit, apiKeyInput))
                        editingService = null
                        apiKeyInput = ""
                    },
                    enabled = apiKeyInput.isNotBlank(),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingService = null }) { Text("Cancel") }
            },
        )
    }

    pendingConfirmation?.let { pending ->
        val (title, message, confirmLabel) =
            when (pending) {
                PendingConfirmation.ResetOnboarding -> {
                    Triple(
                        "Reset onboarding?",
                        "The onboarding flow will be shown again on the next app launch.",
                        "Reset Onboarding",
                    )
                }

                PendingConfirmation.ResetInterval -> {
                    Triple(
                        "Reset update interval?",
                        "The weather check interval will be reset to $DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS hours.",
                        "Reset Interval",
                    )
                }

                PendingConfirmation.ClearAllApiKeys -> {
                    Triple(
                        "Clear all API keys?",
                        "This removes your saved OpenWeatherMap, Tomorrow.io, and WeatherAPI keys.",
                        "Clear All Keys",
                    )
                }

                PendingConfirmation.ClearAllPreferences -> {
                    Triple(
                        "Clear all preferences?",
                        "This resets onboarding, update interval, weather service, API keys, and last check time to defaults.",
                        "Clear All Preferences",
                    )
                }

                PendingConfirmation.ClearWeatherCache -> {
                    Triple(
                        "Clear weather cache?",
                        "This deletes ${state.forecastCount} cached forecast(s). New forecasts will be fetched on the next weather check.",
                        "Clear Cache",
                    )
                }

                is PendingConfirmation.ClearApiKey -> {
                    Triple(
                        "Clear API key?",
                        "This removes the saved API key for ${weatherServiceDisplayName(pending.service)}.",
                        "Clear Key",
                    )
                }
            }

        ConfirmActionDialog(
            title = title,
            message = message,
            confirmLabel = confirmLabel,
            onConfirm = {
                pendingConfirmation = null
                when (pending) {
                    PendingConfirmation.ResetOnboarding -> {
                        state.eventSink(StateManagementScreen.Event.ResetOnboarding)
                    }

                    PendingConfirmation.ResetInterval -> {
                        state.eventSink(StateManagementScreen.Event.ResetUpdateInterval)
                    }

                    PendingConfirmation.ClearAllApiKeys -> {
                        state.eventSink(StateManagementScreen.Event.ClearAllApiKeys)
                    }

                    PendingConfirmation.ClearAllPreferences -> {
                        state.eventSink(StateManagementScreen.Event.ClearAllPreferences)
                    }

                    PendingConfirmation.ClearWeatherCache -> {
                        state.eventSink(StateManagementScreen.Event.ClearWeatherCache)
                    }

                    is PendingConfirmation.ClearApiKey -> {
                        state.eventSink(StateManagementScreen.Event.ClearApiKey(pending.service))
                    }
                }
            },
            onDismiss = { pendingConfirmation = null },
        )
    }
}

@Composable
private fun HomeBannerSimulationCard(
    isNotificationsDisabledSimulated: Boolean,
    lastFailure: BackgroundCheckFailure?,
    onToggleNotificationsDisabled: (Boolean) -> Unit,
    onSimulateAuthFailure: () -> Unit,
    onSimulateNetworkFailure: () -> Unit,
    onClearFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Home Screen Banner Simulations",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Simulate warning banners on the Home screen without modifying system settings or breaking API keys.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notifications Disabled Banner",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Simulates revoked POST_NOTIFICATIONS (#661)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = isNotificationsDisabledSimulated,
                    onCheckedChange = onToggleNotificationsDisabled,
                )
            }
            Text(
                text =
                    if (lastFailure != null) {
                        "Active failure: ${lastFailure.type.name} (${lastFailure.serviceName})"
                    } else {
                        "Active failure: None"
                    },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onSimulateAuthFailure,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Simulate API Key / Quota Failure (#660)")
            }
            OutlinedButton(
                onClick = onSimulateNetworkFailure,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Simulate Network Failure (#660)")
            }
            OutlinedButton(
                onClick = onClearFailure,
                enabled = lastFailure != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Clear Simulated Failure")
            }
        }
    }
}

@Composable
private fun PreferencesViewerCard(
    state: StateManagementScreen.State,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Current Preferences",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            InfoRow(
                label = "Weather Service",
                value = weatherServiceDisplayName(state.selectedService),
            )
            InfoRow(
                label = "Update Frequency",
                value = "${state.updateIntervalHours} hours",
            )
            InfoRow(
                label = "Onboarding Complete",
                value = if (state.isOnboardingCompleted) "Yes" else "No",
            )
            InfoRow(
                label = "Last Check",
                value = if (state.lastCheckTime > 0) formatDate(state.lastCheckTime) else "Never",
            )

            Text(
                text = "API Keys (masked)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            state.apiKeys.forEach { key ->
                InfoRow(label = key.label, value = key.maskedValue)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigurationCard(
    state: StateManagementScreen.State,
    onSelectService: (WeatherForecastService) -> Unit,
    onSelectInterval: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var serviceDropdownExpanded by remember { mutableStateOf(false) }
    val enabledServices = WeatherForecastService.entries.filter { it.isEnabled }

    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Edit Preferences",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            ExposedDropdownMenuBox(
                expanded = serviceDropdownExpanded,
                onExpandedChange = { serviceDropdownExpanded = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = weatherServiceDisplayName(state.selectedService),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Weather Service") },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = serviceDropdownExpanded)
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )

                ExposedDropdownMenu(
                    expanded = serviceDropdownExpanded,
                    onDismissRequest = { serviceDropdownExpanded = false },
                ) {
                    enabledServices.forEach { service ->
                        DropdownMenuItem(
                            text = { Text(weatherServiceDisplayName(service)) },
                            onClick = {
                                serviceDropdownExpanded = false
                                onSelectService(service)
                            },
                        )
                    }
                }
            }

            Text(
                text = "Update Interval",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                supportedWeatherUpdateInterval.forEach { hours ->
                    FilterChip(
                        selected = state.updateIntervalHours == hours,
                        onClick = { onSelectInterval(hours) },
                        label = { Text("$hours hours") },
                    )
                }
            }
        }
    }
}

@Composable
private fun ApiKeysCard(
    state: StateManagementScreen.State,
    onEditClick: (ApiKeyStatus) -> Unit,
    onClearClick: (ApiKeyStatus) -> Unit,
    onClearAllClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "API Keys",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "User-provided keys are stored in DataStore (not in the Room database).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            state.apiKeys.forEach { status ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = status.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = status.maskedValue,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (status.isSet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onEditClick(status) }) {
                            Text(if (status.isSet) "Replace" else "Set")
                        }
                        if (status.isSet) {
                            OutlinedButton(onClick = { onClearClick(status) }) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onClearAllClick,
                modifier = Modifier.fillMaxWidth(),
                enabled = state.apiKeys.any { it.isSet },
            ) {
                Text("Clear All API Keys", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CacheManagementCard(
    state: StateManagementScreen.State,
    onClearCacheClick: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Cache Management",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            InfoRow(label = "Cached Forecasts", value = state.forecastCount.toString())

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Refresh")
                }
                OutlinedButton(
                    onClick = onClearCacheClick,
                    modifier = Modifier.weight(1f),
                    enabled = state.forecastCount > 0,
                ) {
                    Text("Clear Cache")
                }
            }
        }
    }
}

@Composable
private fun ResetActionsCard(
    onResetOnboarding: () -> Unit,
    onResetInterval: () -> Unit,
    onClearAllPreferences: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Reset Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "All reset actions ask for confirmation before changing preferences.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedButton(
                onClick = onResetOnboarding,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reset Onboarding")
            }

            OutlinedButton(
                onClick = onResetInterval,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reset Update Frequency")
            }

            OutlinedButton(
                onClick = onClearAllPreferences,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Clear All Preferences", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Preview(showBackground = true, name = "Light Mode")
@Preview(
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
    name = "Dark Mode",
)
@Composable
fun StateManagementScreenPreview() {
    val sampleState =
        StateManagementScreen.State(
            selectedService = WeatherForecastService.WEATHER_API,
            updateIntervalHours = 12,
            isOnboardingCompleted = true,
            lastCheckTime = System.currentTimeMillis() - 3_600_000,
            apiKeys =
                listOf(
                    ApiKeyStatus(WeatherForecastService.OPEN_WEATHER_MAP, "OpenWeatherMap", true, "Not set", false),
                    ApiKeyStatus(WeatherForecastService.TOMORROW_IO, "Tomorrow.io", true, "****abcd", true),
                    ApiKeyStatus(WeatherForecastService.WEATHER_API, "WeatherAPI", true, "****wxyz", true),
                    ApiKeyStatus(WeatherForecastService.VISUAL_CROSSING, "Visual Crossing", true, "Not set", false),
                ),
            forecastCount = 4,
            eventSink = {},
        )
    WeatherAlertAppTheme {
        StateManagementScreen(state = sampleState)
    }
}
