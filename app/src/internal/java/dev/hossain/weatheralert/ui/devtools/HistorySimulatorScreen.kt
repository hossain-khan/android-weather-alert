package dev.hossain.weatheralert.ui.devtools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.screen.Screen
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
import kotlinx.parcelize.Parcelize
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Developer tool for generating test alert history data.
 *
 * Generated entries are flagged as test data (`is_test = 1`) so they can be cleared
 * independently from real user history. Supports quick templates and a custom generator
 * with an explicit date range and count.
 */
@Parcelize
data object HistorySimulatorScreen : Screen {
    data class State(
        val stats: HistoryStats = HistoryStats(0, 0, 0, 0, 0, 0),
        val isGenerating: Boolean = false,
        val message: String? = null,
        val messageId: Long = 0L,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data class GenerateTemplate(
            val template: HistoryTemplate,
        ) : Event

        data class GenerateCustom(
            val count: Int,
            val startTime: Long,
            val endTime: Long,
        ) : Event

        data object ClearTestHistory : Event

        data object ClearAllHistory : Event

        data object Refresh : Event
    }
}

data class HistoryTemplate(
    val name: String,
    val description: String,
    val count: Int,
    val timeRangeHours: Long,
    val categories: List<WeatherAlertCategory>,
)

internal val historyTemplates =
    listOf(
        HistoryTemplate(
            name = "Recent Alerts",
            description = "5 test alerts in last 24 hours",
            count = 5,
            timeRangeHours = 24,
            categories = listOf(WeatherAlertCategory.SNOW_FALL, WeatherAlertCategory.RAIN_FALL),
        ),
        HistoryTemplate(
            name = "This Week History",
            description = "15 test alerts spread across the week",
            count = 15,
            timeRangeHours = 24 * 7,
            categories = listOf(WeatherAlertCategory.SNOW_FALL, WeatherAlertCategory.RAIN_FALL),
        ),
        HistoryTemplate(
            name = "Last Month Mixed",
            description = "30 diverse test alerts over 30 days",
            count = 30,
            timeRangeHours = 24 * 30,
            categories = listOf(WeatherAlertCategory.SNOW_FALL, WeatherAlertCategory.RAIN_FALL),
        ),
        HistoryTemplate(
            name = "Stress Test",
            description = "100 test alerts for performance testing",
            count = 100,
            timeRangeHours = 24 * 90,
            categories = listOf(WeatherAlertCategory.SNOW_FALL, WeatherAlertCategory.RAIN_FALL),
        ),
    )

private val sampleHistoryCities =
    listOf(
        "Toronto",
        "Buffalo",
        "Chicago",
        "New York",
        "Seattle",
        "Boston",
        "Montreal",
        "Vancouver",
    )

@AssistedInject
class HistorySimulatorPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val repository: DevToolsRepository,
    ) : Presenter<HistorySimulatorScreen.State> {
        @Composable
        override fun present(): HistorySimulatorScreen.State {
            val scope = rememberCoroutineScope()

            var stats by remember { mutableStateOf(HistoryStats(0, 0, 0, 0, 0, 0)) }
            var isGenerating by remember { mutableStateOf(false) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageId by remember { mutableLongStateOf(0L) }
            var refreshTrigger by remember { mutableIntStateOf(0) }

            fun postMessage(text: String) {
                message = text
                messageId++
            }

            fun generate(
                label: String,
                count: Int,
                startTime: Long,
                endTime: Long,
                categories: List<WeatherAlertCategory>,
            ) {
                if (isGenerating) return
                scope.launch {
                    isGenerating = true
                    runCatching {
                        if (count !in 1..1_000) error("Count must be between 1 and 1000")
                        if (startTime >= endTime) error("Start date must be before end date")
                        repository.generateAlertHistory(
                            count = count,
                            startTime = startTime,
                            endTime = endTime,
                            cities = sampleHistoryCities,
                            categories = categories,
                        )
                    }.onSuccess { inserted ->
                        Timber.tag("DevPortal").d("Generated $inserted history entries from $label")
                        postMessage("Generated $inserted test history entr${if (inserted == 1) "y" else "ies"} ($label)")
                        refreshTrigger++
                    }.onFailure { error ->
                        Timber.tag("DevPortal").e(error, "Failed to generate history from $label")
                        postMessage("Failed to generate history: ${error.message}")
                    }
                    isGenerating = false
                }
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(HistorySimulatorScreen::class)
                Timber.tag("DevPortal").d("History Simulator opened")
            }

            LaunchedEffect(refreshTrigger) {
                runCatching { repository.getHistoryStats() }
                    .onSuccess { stats = it }
                    .onFailure {
                        Timber.tag("DevPortal").e(it, "Failed to load history stats")
                        postMessage("Failed to load history stats: ${it.message}")
                    }
            }

            return HistorySimulatorScreen.State(
                stats = stats,
                isGenerating = isGenerating,
                message = message,
                messageId = messageId,
            ) { event ->
                when (event) {
                    HistorySimulatorScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    is HistorySimulatorScreen.Event.GenerateTemplate -> {
                        val now = System.currentTimeMillis()
                        generate(
                            label = event.template.name,
                            count = event.template.count,
                            startTime = now - TimeUnit.HOURS.toMillis(event.template.timeRangeHours),
                            endTime = now,
                            categories = event.template.categories,
                        )
                    }

                    is HistorySimulatorScreen.Event.GenerateCustom -> {
                        generate(
                            label = "Custom range",
                            count = event.count,
                            startTime = event.startTime,
                            endTime = event.endTime,
                            categories = listOf(WeatherAlertCategory.SNOW_FALL, WeatherAlertCategory.RAIN_FALL),
                        )
                    }

                    HistorySimulatorScreen.Event.ClearTestHistory -> {
                        scope.launch {
                            runCatching { repository.clearTestHistory() }
                                .onSuccess { count ->
                                    postMessage("Cleared $count test history entr${if (count == 1) "y" else "ies"}")
                                    refreshTrigger++
                                }.onFailure { postMessage("Failed to clear test history: ${it.message}") }
                        }
                    }

                    HistorySimulatorScreen.Event.ClearAllHistory -> {
                        scope.launch {
                            runCatching { repository.clearAllHistory() }
                                .onSuccess { count ->
                                    postMessage("Cleared all $count history entries")
                                    refreshTrigger++
                                }.onFailure { postMessage("Failed to clear history: ${it.message}") }
                        }
                    }

                    HistorySimulatorScreen.Event.Refresh -> {
                        refreshTrigger++
                    }
                }
            }
        }

        @CircuitInject(HistorySimulatorScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): HistorySimulatorPresenter
        }
    }

@CircuitInject(HistorySimulatorScreen::class, AppScope::class)
@Composable
fun HistorySimulatorScreen(
    state: HistorySimulatorScreen.State,
    modifier: Modifier = Modifier,
) {
    DevToolsScaffold(
        title = "History Simulator",
        message = state.message,
        messageId = state.messageId,
        onBack = { state.eventSink(HistorySimulatorScreen.Event.GoBack) },
        modifier = modifier,
    ) { contentPaddingValues ->
        HistorySimulatorContent(
            state = state,
            modifier =
                Modifier
                    .padding(contentPaddingValues)
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding),
        )
    }
}

@Composable
private fun HistorySimulatorContent(
    state: HistorySimulatorScreen.State,
    modifier: Modifier = Modifier,
) {
    var showClearTestDialog by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.isGenerating) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        TemplateCard(
            isGenerating = state.isGenerating,
            onTemplateClick = { template ->
                state.eventSink(HistorySimulatorScreen.Event.GenerateTemplate(template))
            },
        )

        CustomGeneratorCard(
            isGenerating = state.isGenerating,
            onGenerate = { count, startTime, endTime ->
                state.eventSink(HistorySimulatorScreen.Event.GenerateCustom(count, startTime, endTime))
            },
        )

        StatisticsCard(stats = state.stats)

        ManagementCard(
            stats = state.stats,
            isGenerating = state.isGenerating,
            onClearTestClick = { showClearTestDialog = true },
            onClearAllClick = { showClearAllDialog = true },
        )
    }

    val testEntryWord = if (state.stats.testCount == 1) "entry" else "entries"
    if (showClearTestDialog) {
        ConfirmActionDialog(
            title = "Clear test history?",
            message =
                "This will delete ${state.stats.testCount} test history $testEntryWord " +
                    "generated by the Developer Portal. Real history is not affected.",
            confirmLabel = "Clear Test History",
            onConfirm = {
                showClearTestDialog = false
                state.eventSink(HistorySimulatorScreen.Event.ClearTestHistory)
            },
            onDismiss = { showClearTestDialog = false },
        )
    }

    if (showClearAllDialog) {
        ConfirmActionDialog(
            title = "Clear ALL history?",
            message = "This will delete all ${state.stats.totalCount} history entries, including real user history. This cannot be undone.",
            confirmLabel = "Clear All",
            onConfirm = {
                showClearAllDialog = false
                state.eventSink(HistorySimulatorScreen.Event.ClearAllHistory)
            },
            onDismiss = { showClearAllDialog = false },
        )
    }
}

@Composable
private fun TemplateCard(
    isGenerating: Boolean,
    onTemplateClick: (HistoryTemplate) -> Unit,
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
                text = "Quick Templates",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Generate test history data instantly from templates",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            historyTemplates.forEach { template ->
                ElevatedCard(
                    onClick = { onTemplateClick(template) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isGenerating,
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = template.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = template.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "${template.count}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomGeneratorCard(
    isGenerating: Boolean,
    onGenerate: (count: Int, startTime: Long, endTime: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = remember { System.currentTimeMillis() }
    var customCount by remember { mutableFloatStateOf(10f) }
    var startTime by remember { mutableLongStateOf(now - TimeUnit.DAYS.toMillis(30)) }
    var endTime by remember { mutableLongStateOf(now) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }

    val count = customCount.toInt().coerceIn(1, 100)
    val isRangeValid = startTime < endTime

    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Custom Generator",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Generate $count test history entr${if (count == 1) "y" else "ies"} between the selected dates",
                style = MaterialTheme.typography.bodyMedium,
            )

            Slider(
                value = customCount,
                onValueChange = { customCount = it },
                valueRange = 1f..100f,
                steps = 98,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isGenerating,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { showStartPicker = true },
                    modifier = Modifier.weight(1f),
                    enabled = !isGenerating,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Start date", style = MaterialTheme.typography.labelSmall)
                        Text(formatDateOnly(startTime), style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedButton(
                    onClick = { showEndPicker = true },
                    modifier = Modifier.weight(1f),
                    enabled = !isGenerating,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("End date", style = MaterialTheme.typography.labelSmall)
                        Text(formatDateOnly(endTime), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (!isRangeValid) {
                Text(
                    text = "Start date must be before end date",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick = { onGenerate(count, startTime, endTime) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isGenerating && isRangeValid,
            ) {
                Text("Generate History")
            }
        }
    }

    if (showStartPicker) {
        DevToolsDatePickerDialog(
            initialDateMillis = startTime,
            onDateSelected = { startTime = it },
            onDismiss = { showStartPicker = false },
        )
    }

    if (showEndPicker) {
        DevToolsDatePickerDialog(
            initialDateMillis = endTime,
            onDateSelected = { endTime = it },
            onDismiss = { showEndPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DevToolsDatePickerDialog(
    initialDateMillis: Long,
    onDateSelected: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialDateMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    datePickerState.selectedDateMillis?.let(onDateSelected)
                    onDismiss()
                },
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    ) {
        DatePicker(state = datePickerState)
    }
}

@Composable
private fun StatisticsCard(
    stats: HistoryStats,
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
                text = "Current History Statistics",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            InfoRow(label = "Total History", value = stats.totalCount.toString())
            InfoRow(label = "Test Entries", value = stats.testCount.toString())
            InfoRow(label = "Last 7 Days", value = stats.last7DaysCount.toString())
            InfoRow(label = "Last 30 Days", value = stats.last30DaysCount.toString())
            InfoRow(label = "Snow Alerts", value = stats.snowCount.toString())
            InfoRow(label = "Rain Alerts", value = stats.rainCount.toString())
        }
    }
}

@Composable
private fun ManagementCard(
    stats: HistoryStats,
    isGenerating: Boolean,
    onClearTestClick: () -> Unit,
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
                text = "Management Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            OutlinedButton(
                onClick = onClearTestClick,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isGenerating && stats.testCount > 0,
            ) {
                Text("Clear Test History (${stats.testCount})")
            }

            OutlinedButton(
                onClick = onClearAllClick,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isGenerating && stats.totalCount > 0,
            ) {
                Text("Clear All History (${stats.totalCount})", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun formatDateOnly(timestamp: Long): String = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(timestamp))

@Preview(showBackground = true, name = "Light Mode")
@Preview(
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
    name = "Dark Mode",
)
@Composable
fun HistorySimulatorScreenPreview() {
    val sampleState =
        HistorySimulatorScreen.State(
            stats =
                HistoryStats(
                    totalCount = 30,
                    last7DaysCount = 10,
                    last30DaysCount = 30,
                    snowCount = 18,
                    rainCount = 12,
                    testCount = 25,
                ),
            eventSink = {},
        )
    WeatherAlertAppTheme {
        HistorySimulatorScreen(state = sampleState)
    }
}
