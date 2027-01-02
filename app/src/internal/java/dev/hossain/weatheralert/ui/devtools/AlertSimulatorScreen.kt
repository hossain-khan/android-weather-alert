package dev.hossain.weatheralert.ui.devtools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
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
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.hossain.weatheralert.util.Analytics
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Developer tool for simulating weather alerts.
 *
 * Allows developers to create test weather alerts quickly without configuring them manually.
 * All test data is marked with the `[TEST]` prefix by [DevToolsRepository] for easy cleanup.
 */
@CircuitSerializable(AppScope::class)
data object AlertSimulatorScreen : Screen {
    data class State(
        val testAlerts: List<TestAlertItem> = emptyList(),
        val citySuggestions: List<CityOption> = emptyList(),
        val popularCities: List<CityOption> = emptyList(),
        val isLoading: Boolean = false,
        val message: String? = null,
        val messageId: Long = 0L,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data class CreatePreset(
            val preset: AlertPreset,
        ) : Event

        data class CreateCustomAlert(
            val cityId: Long,
            val category: WeatherAlertCategory,
            val thresholdText: String,
            val notes: String,
        ) : Event

        data class DeleteAlert(
            val alertId: Long,
        ) : Event

        data object DeleteAllTestAlerts : Event

        data class CityQueryChanged(
            val query: String,
        ) : Event

        data object Refresh : Event
    }
}

/**
 * Lightweight display model for a test alert row.
 */
data class TestAlertItem(
    val id: Long,
    val cityName: String,
    val category: WeatherAlertCategory,
    val threshold: Float,
    val notes: String,
)

/**
 * Lightweight display model for a city suggestion/chip.
 */
data class CityOption(
    val id: Long,
    val name: String,
    val region: String,
)

data class AlertPreset(
    val name: String,
    val cityName: String,
    val category: WeatherAlertCategory,
    val threshold: Float,
    val notes: String,
)

internal val alertPresets =
    listOf(
        AlertPreset(
            name = "Toronto Snow - Low",
            cityName = "Toronto",
            category = WeatherAlertCategory.SNOW_FALL,
            threshold = 1f,
            notes = "[TEST] Low threshold snow alert for testing",
        ),
        AlertPreset(
            name = "NYC Rain - High",
            cityName = "New York",
            category = WeatherAlertCategory.RAIN_FALL,
            threshold = 25f,
            notes = "[TEST] High threshold rain alert for testing",
        ),
        AlertPreset(
            name = "Buffalo Snow - Medium",
            cityName = "Buffalo",
            category = WeatherAlertCategory.SNOW_FALL,
            threshold = 10f,
            notes = "[TEST] Medium threshold snow alert for testing",
        ),
        AlertPreset(
            name = "Chicago Rain - Custom",
            cityName = "Chicago",
            category = WeatherAlertCategory.RAIN_FALL,
            threshold = 15f,
            notes = "[TEST] Custom rain alert for Chicago testing",
        ),
    )

@AssistedInject
class AlertSimulatorPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val repository: DevToolsRepository,
    ) : Presenter<AlertSimulatorScreen.State> {
        @Composable
        override fun present(): AlertSimulatorScreen.State {
            val scope = rememberCoroutineScope()

            var testAlerts by remember { mutableStateOf<List<TestAlertItem>>(emptyList()) }
            var popularCities by remember { mutableStateOf<List<CityOption>>(emptyList()) }
            var citySuggestions by remember { mutableStateOf<List<CityOption>>(emptyList()) }
            var cityQuery by remember { mutableStateOf("") }
            var isLoading by remember { mutableStateOf(false) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageId by remember { mutableLongStateOf(0L) }
            var refreshTrigger by remember { mutableIntStateOf(0) }

            fun postMessage(text: String) {
                message = text
                messageId++
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(AlertSimulatorScreen::class)
                Timber.tag("DevPortal").d("Alert Simulator opened")
            }

            LaunchedEffect(refreshTrigger) {
                isLoading = true
                runCatching {
                    testAlerts =
                        repository.getTestAlerts().map { userCityAlert ->
                            TestAlertItem(
                                id = userCityAlert.alert.id,
                                cityName = userCityAlert.city.cityName,
                                category = userCityAlert.alert.alertCategory,
                                threshold = userCityAlert.alert.threshold,
                                notes = userCityAlert.alert.notes,
                            )
                        }
                    if (popularCities.isEmpty()) {
                        popularCities =
                            repository.getPopularCities(limit = 10).map { city ->
                                CityOption(
                                    id = city.id,
                                    name = city.cityName,
                                    region = city.provStateName ?: city.country,
                                )
                            }
                    }
                }.onFailure {
                    Timber.tag("DevPortal").e(it, "Failed to load alert simulator data")
                    postMessage("Failed to load test alerts: ${it.message}")
                }
                isLoading = false
            }

            LaunchedEffect(cityQuery) {
                val query = cityQuery.trim()
                if (query.isEmpty()) {
                    citySuggestions = emptyList()
                } else {
                    citySuggestions =
                        runCatching { repository.searchCitiesStartingWith(query, limit = 20) }
                            .getOrElse { emptyList() }
                            .map { city ->
                                CityOption(
                                    id = city.id,
                                    name = city.cityName,
                                    region = city.provStateName ?: city.country,
                                )
                            }
                }
            }

            return AlertSimulatorScreen.State(
                testAlerts = testAlerts,
                citySuggestions = citySuggestions,
                popularCities = popularCities,
                isLoading = isLoading,
                message = message,
                messageId = messageId,
            ) { event ->
                when (event) {
                    AlertSimulatorScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    is AlertSimulatorScreen.Event.CreatePreset -> {
                        val preset = event.preset
                        scope.launch {
                            runCatching {
                                val city =
                                    repository.findCityByNameStartingWith(preset.cityName)
                                        ?: error("City '${preset.cityName}' was not found in the city database")
                                repository.createTestAlert(
                                    cityId = city.id,
                                    category = preset.category,
                                    threshold = preset.threshold,
                                    notes = preset.notes,
                                )
                            }.onSuccess { alertId ->
                                Timber.tag("DevPortal").d("Created preset alert '${preset.name}': ID=$alertId")
                                postMessage("${preset.name} created (ID $alertId)")
                                refreshTrigger++
                            }.onFailure { error ->
                                Timber.tag("DevPortal").e(error, "Failed to create preset alert '${preset.name}'")
                                postMessage("Failed to create ${preset.name}: ${error.message}")
                            }
                        }
                    }

                    is AlertSimulatorScreen.Event.CreateCustomAlert -> {
                        scope.launch {
                            val threshold = event.thresholdText.trim().toFloatOrNull()
                            when {
                                event.cityId <= 0L -> {
                                    postMessage("Please select a city")
                                }

                                threshold == null || threshold <= 0f -> {
                                    postMessage("Please enter a threshold greater than 0")
                                }

                                else -> {
                                    runCatching {
                                        repository.createTestAlert(
                                            cityId = event.cityId,
                                            category = event.category,
                                            threshold = threshold,
                                            notes = event.notes.trim().ifEmpty { "Custom test alert" },
                                        )
                                    }.onSuccess { alertId ->
                                        Timber
                                            .tag("DevPortal")
                                            .d("Created custom alert: ID=$alertId, cityId=${event.cityId}, category=${event.category}")
                                        postMessage("Alert created (ID $alertId)")
                                        refreshTrigger++
                                    }.onFailure { error ->
                                        Timber.tag("DevPortal").e(error, "Failed to create custom alert")
                                        postMessage("Failed to create alert: ${error.message}")
                                    }
                                }
                            }
                        }
                    }

                    is AlertSimulatorScreen.Event.DeleteAlert -> {
                        scope.launch {
                            runCatching { repository.deleteTestAlert(event.alertId) }
                                .onSuccess {
                                    postMessage("Deleted alert ID ${event.alertId}")
                                    refreshTrigger++
                                }.onFailure { error ->
                                    postMessage("Failed to delete alert: ${error.message}")
                                }
                        }
                    }

                    AlertSimulatorScreen.Event.DeleteAllTestAlerts -> {
                        scope.launch {
                            runCatching { repository.deleteAllTestAlerts() }
                                .onSuccess { count ->
                                    Timber.tag("DevPortal").d("Deleted $count test alerts")
                                    postMessage("Deleted $count test alert(s)")
                                    refreshTrigger++
                                }.onFailure { error ->
                                    postMessage("Failed to delete test alerts: ${error.message}")
                                }
                        }
                    }

                    is AlertSimulatorScreen.Event.CityQueryChanged -> {
                        cityQuery = event.query
                    }

                    AlertSimulatorScreen.Event.Refresh -> {
                        refreshTrigger++
                    }
                }
            }
        }

        @CircuitInject(AlertSimulatorScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): AlertSimulatorPresenter
        }
    }

@CircuitInject(AlertSimulatorScreen::class, AppScope::class)
@Composable
fun AlertSimulatorScreen(
    state: AlertSimulatorScreen.State,
    modifier: Modifier = Modifier,
) {
    DevToolsScaffold(
        title = "Alert Simulator",
        message = state.message,
        messageId = state.messageId,
        onBack = { state.eventSink(AlertSimulatorScreen.Event.GoBack) },
        modifier = modifier,
    ) { contentPaddingValues ->
        AlertSimulatorContent(
            state = state,
            modifier =
                Modifier
                    .padding(contentPaddingValues)
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding),
        )
    }
}

@Composable
private fun AlertSimulatorContent(
    state: AlertSimulatorScreen.State,
    modifier: Modifier = Modifier,
) {
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var pendingDeleteAlert by remember { mutableStateOf<TestAlertItem?>(null) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        QuickPresetsCard(
            onPresetClick = { preset ->
                state.eventSink(AlertSimulatorScreen.Event.CreatePreset(preset))
            },
        )

        CustomAlertBuilderCard(
            state = state,
            onResetForm = { state.eventSink(AlertSimulatorScreen.Event.CityQueryChanged("")) },
        )

        ExistingTestAlertsCard(
            testAlerts = state.testAlerts,
            onDeleteClick = { alert -> pendingDeleteAlert = alert },
            onDeleteAllClick = { showDeleteAllDialog = true },
        )
    }

    if (showDeleteAllDialog) {
        ConfirmActionDialog(
            title = "Delete all test alerts?",
            message = "This will delete ${state.testAlerts.size} test alert(s) marked with [TEST]. Real alerts are not affected.",
            confirmLabel = "Delete All",
            onConfirm = {
                showDeleteAllDialog = false
                state.eventSink(AlertSimulatorScreen.Event.DeleteAllTestAlerts)
            },
            onDismiss = { showDeleteAllDialog = false },
        )
    }

    pendingDeleteAlert?.let { alert ->
        ConfirmActionDialog(
            title = "Delete test alert?",
            message =
                "Delete test alert #${alert.id} for ${alert.cityName} " +
                    "(${alertCategoryLabel(alert.category)}, ${alert.threshold}mm)?",
            confirmLabel = "Delete",
            onConfirm = {
                pendingDeleteAlert = null
                state.eventSink(AlertSimulatorScreen.Event.DeleteAlert(alert.id))
            },
            onDismiss = { pendingDeleteAlert = null },
        )
    }
}

@Composable
private fun QuickPresetsCard(
    onPresetClick: (AlertPreset) -> Unit,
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
                text = "Quick Presets",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Tap a preset to create a test alert instantly",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            alertPresets.forEach { preset ->
                ElevatedCard(
                    onClick = { onPresetClick(preset) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${preset.cityName} • ${alertCategoryLabel(preset.category)} • ${preset.threshold}mm",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomAlertBuilderCard(
    state: AlertSimulatorScreen.State,
    onResetForm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedCity by remember { mutableStateOf<CityOption?>(null) }
    var citySearchQuery by remember { mutableStateOf("") }
    var cityExpanded by remember { mutableStateOf(false) }
    var alertCategory by remember { mutableStateOf(WeatherAlertCategory.SNOW_FALL) }
    var threshold by remember { mutableStateOf("10.0") }
    var notes by remember { mutableStateOf("[TEST] ") }

    val thresholdValue = threshold.trim().toFloatOrNull()
    val isThresholdInvalid = threshold.isNotBlank() && (thresholdValue == null || thresholdValue <= 0f)
    val canCreate = selectedCity != null && thresholdValue != null && thresholdValue > 0f

    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Custom Alert Builder",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            if (state.popularCities.isNotEmpty()) {
                Text(
                    text = "Popular cities",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.popularCities.forEach { city ->
                        FilterChip(
                            selected = selectedCity?.id == city.id,
                            onClick = {
                                selectedCity = city
                                citySearchQuery = ""
                                cityExpanded = false
                                onResetForm()
                            },
                            label = { Text(city.name) },
                        )
                    }
                }
            }

            ExposedDropdownMenuBox(
                expanded = cityExpanded && state.citySuggestions.isNotEmpty(),
                onExpandedChange = { cityExpanded = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = selectedCity?.let { "${it.name}, ${it.region}" } ?: citySearchQuery,
                    onValueChange = { query ->
                        citySearchQuery = query
                        selectedCity = null
                        cityExpanded = true
                        state.eventSink(AlertSimulatorScreen.Event.CityQueryChanged(query))
                    },
                    label = { Text("City") },
                    placeholder = { Text("Start typing city name...") },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = cityExpanded && state.citySuggestions.isNotEmpty())
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                    singleLine = true,
                )

                ExposedDropdownMenu(
                    expanded = cityExpanded && state.citySuggestions.isNotEmpty(),
                    onDismissRequest = { cityExpanded = false },
                ) {
                    state.citySuggestions.forEach { city ->
                        DropdownMenuItem(
                            text = { Text("${city.name}, ${city.region}") },
                            onClick = {
                                selectedCity = city
                                citySearchQuery = ""
                                cityExpanded = false
                                state.eventSink(AlertSimulatorScreen.Event.CityQueryChanged(""))
                            },
                        )
                    }
                }
            }

            AlertCategoryDropdown(
                selectedCategory = alertCategory,
                onCategorySelected = { alertCategory = it },
            )

            OutlinedTextField(
                value = threshold,
                onValueChange = { threshold = it },
                label = { Text("Threshold (mm)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = isThresholdInvalid,
                supportingText = {
                    if (isThresholdInvalid) {
                        Text("Enter a number greater than 0")
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                supportingText = { Text("Saved with a [TEST] prefix so it can be cleaned up safely") },
            )

            Button(
                onClick = {
                    val city = selectedCity ?: return@Button
                    state.eventSink(
                        AlertSimulatorScreen.Event.CreateCustomAlert(
                            cityId = city.id,
                            category = alertCategory,
                            thresholdText = threshold,
                            notes = notes,
                        ),
                    )
                    selectedCity = null
                    citySearchQuery = ""
                    threshold = "10.0"
                    notes = "[TEST] "
                },
                enabled = canCreate,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Create Alert")
            }
        }
    }
}

@Composable
private fun ExistingTestAlertsCard(
    testAlerts: List<TestAlertItem>,
    onDeleteClick: (TestAlertItem) -> Unit,
    onDeleteAllClick: () -> Unit,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Test Alerts (${testAlerts.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                if (testAlerts.isNotEmpty()) {
                    OutlinedButton(onClick = onDeleteAllClick) {
                        Text("Delete All", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (testAlerts.isEmpty()) {
                Text(
                    text = "No test alerts yet. Create one using presets or the custom builder above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                testAlerts.forEach { alert ->
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${alert.cityName} - ${alert.category.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "ID: ${alert.id} • Threshold: ${alert.threshold}mm",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (alert.notes.isNotEmpty()) {
                                    Text(
                                        text = alert.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                    )
                                }
                            }

                            IconButton(onClick = { onDeleteClick(alert) }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete test alert ${alert.id}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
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
fun AlertSimulatorScreenPreview() {
    val sampleState =
        AlertSimulatorScreen.State(
            testAlerts =
                listOf(
                    TestAlertItem(
                        id = 1,
                        cityName = "Toronto",
                        category = WeatherAlertCategory.SNOW_FALL,
                        threshold = 5f,
                        notes = "[TEST] Preview alert",
                    ),
                ),
            popularCities =
                listOf(
                    CityOption(1, "Toronto", "Ontario"),
                    CityOption(2, "New York", "New York"),
                    CityOption(3, "Chicago", "Illinois"),
                ),
            eventSink = {},
        )
    WeatherAlertAppTheme {
        AlertSimulatorScreen(state = sampleState)
    }
}
