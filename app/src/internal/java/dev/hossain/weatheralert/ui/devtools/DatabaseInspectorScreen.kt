package dev.hossain.weatheralert.ui.devtools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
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

/**
 * Developer tool for inspecting the Room database state.
 *
 * Shows accurate database statistics using SQL COUNT queries, resolves the real database
 * file path/size, previews data in dialogs, copies the database path, and exports a WAL-safe
 * snapshot to Downloads via MediaStore.
 */
@Parcelize
data object DatabaseInspectorScreen : Screen {
    data class State(
        val stats: DatabaseStatsUi = DatabaseStatsUi(),
        val isLoading: Boolean = true,
        val isExporting: Boolean = false,
        val preview: DataPreview? = null,
        val message: String? = null,
        val messageId: Long = 0L,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data object RefreshStats : Event

        data object ViewAlerts : Event

        data object ViewRecentHistory : Event

        data object ViewSampleCities : Event

        data object CopyDatabasePath : Event

        data object ExportDatabase : Event

        data object DismissPreview : Event
    }
}

data class DatabaseStatsUi(
    val cities: Int = 0,
    val alerts: Int = 0,
    val history: Int = 0,
    val testHistory: Int = 0,
    val forecasts: Int = 0,
    val dbSizeBytes: Long = 0L,
    val dbLastModified: Long = 0L,
    val dbPath: String = "",
    val dbExists: Boolean = false,
)

data class DataPreview(
    val title: String,
    val lines: List<String>,
)

@AssistedInject
class DatabaseInspectorPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val context: Context,
        private val repository: DevToolsRepository,
        private val databaseHelper: DevToolsDatabaseHelper,
    ) : Presenter<DatabaseInspectorScreen.State> {
        @Composable
        override fun present(): DatabaseInspectorScreen.State {
            val scope = rememberCoroutineScope()

            var stats by remember { mutableStateOf(DatabaseStatsUi()) }
            var isLoading by remember { mutableStateOf(true) }
            var isExporting by remember { mutableStateOf(false) }
            var preview by remember { mutableStateOf<DataPreview?>(null) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageId by remember { mutableLongStateOf(0L) }
            var refreshTrigger by remember { mutableIntStateOf(0) }

            fun postMessage(text: String) {
                message = text
                messageId++
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(DatabaseInspectorScreen::class)
                Timber.tag("DevPortal").d("Database Inspector opened")
            }

            LaunchedEffect(refreshTrigger) {
                isLoading = true
                runCatching {
                    val fileInfo = databaseHelper.getDatabaseFileInfo()
                    DatabaseStatsUi(
                        cities = repository.getCityCount(),
                        alerts = repository.getAlertCount(),
                        history = repository.getHistoryCount(),
                        testHistory = repository.getHistoryStats().testCount,
                        forecasts = repository.getForecastCount(),
                        dbSizeBytes = fileInfo.sizeBytes,
                        dbLastModified = fileInfo.lastModified,
                        dbPath = fileInfo.path,
                        dbExists = fileInfo.exists,
                    )
                }.onSuccess { stats = it }
                    .onFailure {
                        Timber.tag("DevPortal").e(it, "Failed to load database stats")
                        postMessage("Failed to load database stats: ${it.message}")
                    }
                isLoading = false
            }

            return DatabaseInspectorScreen.State(
                stats = stats,
                isLoading = isLoading,
                isExporting = isExporting,
                preview = preview,
                message = message,
                messageId = messageId,
            ) { event ->
                when (event) {
                    DatabaseInspectorScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    DatabaseInspectorScreen.Event.RefreshStats -> {
                        refreshTrigger++
                    }

                    DatabaseInspectorScreen.Event.ViewAlerts -> {
                        scope.launch {
                            runCatching {
                                repository.getAllAlerts().take(20).map { userCityAlert ->
                                    val alert = userCityAlert.alert
                                    val testTag = if (alert.notes.contains("[TEST]")) " [TEST]" else ""
                                    "#${alert.id} ${userCityAlert.city.cityName} • ${alertCategoryLabel(alert.alertCategory)} • " +
                                        "${alert.threshold}mm$testTag"
                                }
                            }.onSuccess { lines ->
                                preview =
                                    DataPreview(
                                        title = "Alerts (up to 20)",
                                        lines = lines.ifEmpty { listOf("No alerts found.") },
                                    )
                            }.onFailure { postMessage("Failed to load alerts: ${it.message}") }
                        }
                    }

                    DatabaseInspectorScreen.Event.ViewRecentHistory -> {
                        scope.launch {
                            runCatching {
                                repository.getRecentHistory(limit = 20).map { entry ->
                                    val source = if (entry.isTest) " [TEST]" else ""
                                    "${formatDateShort(entry.triggeredAt)} ${entry.cityName} • " +
                                        "${alertCategoryLabel(entry.alertCategory)} • " +
                                        "${entry.weatherValue.toInt()}mm / ${entry.thresholdValue.toInt()}mm$source"
                                }
                            }.onSuccess { lines ->
                                preview =
                                    DataPreview(
                                        title = "Recent History (up to 20)",
                                        lines = lines.ifEmpty { listOf("No history found.") },
                                    )
                            }.onFailure { postMessage("Failed to load history: ${it.message}") }
                        }
                    }

                    DatabaseInspectorScreen.Event.ViewSampleCities -> {
                        scope.launch {
                            runCatching {
                                repository.getSampleCities(limit = 20).map { city ->
                                    "${city.cityName}, ${city.provStateName ?: city.country} (pop ${city.population ?: 0})"
                                }
                            }.onSuccess { lines ->
                                preview =
                                    DataPreview(
                                        title = "Sample Cities (top 20 by population)",
                                        lines = lines.ifEmpty { listOf("No cities found.") },
                                    )
                            }.onFailure { postMessage("Failed to load cities: ${it.message}") }
                        }
                    }

                    DatabaseInspectorScreen.Event.CopyDatabasePath -> {
                        val path = stats.dbPath
                        if (path.isBlank() || !stats.dbExists) {
                            postMessage("Database path is not available")
                        } else {
                            runCatching {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Weather Alert DB Path", path))
                            }.onSuccess {
                                Timber.tag("DevPortal").d("Copied database path to clipboard: $path")
                                postMessage("Database path copied to clipboard")
                            }.onFailure { postMessage("Failed to copy path: ${it.message}") }
                        }
                    }

                    DatabaseInspectorScreen.Event.ExportDatabase -> {
                        if (!isExporting) {
                            scope.launch {
                                isExporting = true
                                runCatching { databaseHelper.exportDatabaseToDownloads() }
                                    .onSuccess { result ->
                                        when (result) {
                                            is DatabaseExportResult.Success -> {
                                                postMessage("Database exported to ${result.displayLocation}")
                                            }

                                            is DatabaseExportResult.Failure -> {
                                                postMessage("Failed to export database: ${result.reason}")
                                            }
                                        }
                                    }.onFailure {
                                        postMessage("Failed to export database: ${it.message}")
                                    }
                                isExporting = false
                                refreshTrigger++
                            }
                        }
                    }

                    DatabaseInspectorScreen.Event.DismissPreview -> {
                        preview = null
                    }
                }
            }
        }

        @CircuitInject(DatabaseInspectorScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): DatabaseInspectorPresenter
        }
    }

@CircuitInject(DatabaseInspectorScreen::class, AppScope::class)
@Composable
fun DatabaseInspectorScreen(
    state: DatabaseInspectorScreen.State,
    modifier: Modifier = Modifier,
) {
    DevToolsScaffold(
        title = "Database Inspector",
        message = state.message,
        messageId = state.messageId,
        onBack = { state.eventSink(DatabaseInspectorScreen.Event.GoBack) },
        modifier = modifier,
    ) { contentPaddingValues ->
        DatabaseInspectorContent(
            state = state,
            modifier =
                Modifier
                    .padding(contentPaddingValues)
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding),
        )
    }

    state.preview?.let { preview ->
        DataPreviewDialog(
            title = preview.title,
            lines = preview.lines,
            onDismiss = { state.eventSink(DatabaseInspectorScreen.Event.DismissPreview) },
        )
    }
}

@Composable
private fun DatabaseInspectorContent(
    state: DatabaseInspectorScreen.State,
    modifier: Modifier = Modifier,
) {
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

        StatisticsCard(
            stats = state.stats,
            onRefresh = { state.eventSink(DatabaseInspectorScreen.Event.RefreshStats) },
        )

        DatabaseInfoCard(
            stats = state.stats,
            onCopyPath = { state.eventSink(DatabaseInspectorScreen.Event.CopyDatabasePath) },
        )

        QuickViewsCard(
            onViewAlerts = { state.eventSink(DatabaseInspectorScreen.Event.ViewAlerts) },
            onViewHistory = { state.eventSink(DatabaseInspectorScreen.Event.ViewRecentHistory) },
            onViewCities = { state.eventSink(DatabaseInspectorScreen.Event.ViewSampleCities) },
        )

        ExportActionsCard(
            stats = state.stats,
            isExporting = state.isExporting,
            onExport = { state.eventSink(DatabaseInspectorScreen.Event.ExportDatabase) },
        )
    }
}

@Composable
private fun StatisticsCard(
    stats: DatabaseStatsUi,
    onRefresh: () -> Unit,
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
                text = "Database Statistics",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            InfoRow(label = "Cities", value = stats.cities.toString())
            InfoRow(label = "Alerts", value = stats.alerts.toString())
            InfoRow(label = "History Entries", value = stats.history.toString())
            InfoRow(label = "Test History", value = stats.testHistory.toString())
            InfoRow(label = "Cached Forecasts", value = stats.forecasts.toString())
            InfoRow(label = "Database Size", value = formatBytes(stats.dbSizeBytes))
            if (stats.dbLastModified > 0) {
                InfoRow(label = "Last Modified", value = formatDate(stats.dbLastModified))
            }

            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Refresh Statistics")
            }
        }
    }
}

@Composable
private fun DatabaseInfoCard(
    stats: DatabaseStatsUi,
    onCopyPath: () -> Unit,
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
                text = "Database Information",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = if (stats.dbExists) "Location (app.db):" else "Location: Not found",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = stats.dbPath.ifEmpty { "Not found" },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(start = 8.dp),
            )

            OutlinedButton(
                onClick = onCopyPath,
                modifier = Modifier.fillMaxWidth(),
                enabled = stats.dbExists && stats.dbPath.isNotEmpty(),
            ) {
                Text("Copy Database Path")
            }
        }
    }
}

@Composable
private fun QuickViewsCard(
    onViewAlerts: () -> Unit,
    onViewHistory: () -> Unit,
    onViewCities: () -> Unit,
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
                text = "Quick Data Views",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Preview sample data in a scrollable dialog",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ElevatedCard(onClick = onViewAlerts, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "View Alerts (up to 20)",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            ElevatedCard(onClick = onViewHistory, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "View Recent History (up to 20)",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            ElevatedCard(onClick = onViewCities, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Sample Cities (top 20 by population)",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun ExportActionsCard(
    stats: DatabaseStatsUi,
    isExporting: Boolean,
    onExport: () -> Unit,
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
                text = "Export Options",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            if (isExporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Button(
                onClick = onExport,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isExporting && stats.dbExists,
            ) {
                Text("Export Database to Downloads")
            }

            Text(
                text = "Saves a WAL-safe snapshot to Downloads/WeatherAlertDevTools/weather_alert_db_<timestamp>.db",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
fun DatabaseInspectorScreenPreview() {
    val sampleState =
        DatabaseInspectorScreen.State(
            stats =
                DatabaseStatsUi(
                    cities = 76984,
                    alerts = 3,
                    history = 12,
                    testHistory = 8,
                    forecasts = 4,
                    dbSizeBytes = 5_242_880,
                    dbLastModified = System.currentTimeMillis(),
                    dbPath = "/data/user/0/dev.hossain.weatheralert.internal/databases/app.db",
                    dbExists = true,
                ),
            isLoading = false,
            eventSink = {},
        )
    WeatherAlertAppTheme {
        DatabaseInspectorScreen(state = sampleState)
    }
}
