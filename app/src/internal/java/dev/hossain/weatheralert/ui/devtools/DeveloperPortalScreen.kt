package dev.hossain.weatheralert.ui.devtools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import dev.hossain.weatheralert.BuildConfig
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
 * Developer Portal main hub screen providing access to all developer tools.
 *
 * Shows build information, test-data counts, a grouped adaptive grid of tools, and a
 * global "Clean up test data" action. Only available in internal debug builds.
 */
@CircuitSerializable(AppScope::class)
data object DeveloperPortalScreen : Screen {
    data class State(
        val appVersion: String = "",
        val gitCommitHash: String = "",
        val buildVariant: String = "",
        val testAlertCount: Int = 0,
        val historyCount: Int = 0,
        val forecastCacheCount: Int = 0,
        val message: String? = null,
        val messageId: Long = 0L,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data object OpenAlertSimulator : Event

        data object OpenHistorySimulator : Event

        data object OpenNotificationTester : Event

        data object OpenWorkerTester : Event

        data object OpenDatabaseInspector : Event

        data object OpenStateManagement : Event

        data object CleanTestData : Event

        data object RefreshStats : Event
    }
}

@AssistedInject
class DeveloperPortalPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val repository: DevToolsRepository,
    ) : Presenter<DeveloperPortalScreen.State> {
        @Composable
        override fun present(): DeveloperPortalScreen.State {
            val scope = rememberCoroutineScope()

            var testAlertCount by remember { mutableIntStateOf(0) }
            var historyCount by remember { mutableIntStateOf(0) }
            var forecastCacheCount by remember { mutableIntStateOf(0) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageId by remember { mutableLongStateOf(0L) }
            var refreshTrigger by remember { mutableIntStateOf(0) }

            fun postMessage(text: String) {
                message = text
                messageId++
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(DeveloperPortalScreen::class)
                Timber.tag("DevPortal").d("Developer Portal opened")
            }

            LaunchedEffect(refreshTrigger) {
                runCatching {
                    testAlertCount = repository.getTestAlertCount()
                    historyCount = repository.getHistoryCount()
                    forecastCacheCount = repository.getForecastCount()
                }.onFailure {
                    Timber.tag("DevPortal").e(it, "Failed to load portal stats")
                    postMessage("Failed to load test data stats: ${it.message}")
                }
            }

            val buildVariant = "${BuildConfig.FLAVOR} ${BuildConfig.BUILD_TYPE}"

            return DeveloperPortalScreen.State(
                appVersion = "v${BuildConfig.VERSION_NAME}",
                gitCommitHash = BuildConfig.GIT_COMMIT_HASH,
                buildVariant = buildVariant,
                testAlertCount = testAlertCount,
                historyCount = historyCount,
                forecastCacheCount = forecastCacheCount,
                message = message,
                messageId = messageId,
            ) { event ->
                when (event) {
                    DeveloperPortalScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    DeveloperPortalScreen.Event.OpenAlertSimulator -> {
                        Timber.tag("DevPortal").d("Opening Alert Simulator")
                        navigator.goTo(AlertSimulatorScreen)
                    }

                    DeveloperPortalScreen.Event.OpenHistorySimulator -> {
                        Timber.tag("DevPortal").d("Opening History Simulator")
                        navigator.goTo(HistorySimulatorScreen)
                    }

                    DeveloperPortalScreen.Event.OpenNotificationTester -> {
                        Timber.tag("DevPortal").d("Opening Notification Tester")
                        navigator.goTo(NotificationTesterScreen)
                    }

                    DeveloperPortalScreen.Event.OpenWorkerTester -> {
                        Timber.tag("DevPortal").d("Opening Worker Tester")
                        navigator.goTo(WorkerTesterScreen)
                    }

                    DeveloperPortalScreen.Event.OpenDatabaseInspector -> {
                        Timber.tag("DevPortal").d("Opening Database Inspector")
                        navigator.goTo(DatabaseInspectorScreen)
                    }

                    DeveloperPortalScreen.Event.OpenStateManagement -> {
                        Timber.tag("DevPortal").d("Opening State Management")
                        navigator.goTo(StateManagementScreen)
                    }

                    DeveloperPortalScreen.Event.CleanTestData -> {
                        scope.launch {
                            runCatching {
                                val alerts = repository.deleteAllTestAlerts()
                                val history = repository.clearAllHistory()
                                val forecasts = repository.clearForecastCache()
                                Triple(alerts, history, forecasts)
                            }.onSuccess { (alerts, history, forecasts) ->
                                Timber
                                    .tag("DevPortal")
                                    .d("Cleaned test data: alerts=$alerts, history=$history, forecasts=$forecasts")
                                postMessage(
                                    "Cleaned $alerts test alert(s), $history history entr${if (history == 1) "y" else "ies"}, $forecasts forecast(s)",
                                )
                                refreshTrigger++
                            }.onFailure { error ->
                                Timber.tag("DevPortal").e(error, "Failed to clean test data")
                                postMessage("Failed to clean test data: ${error.message}")
                            }
                        }
                    }

                    DeveloperPortalScreen.Event.RefreshStats -> {
                        refreshTrigger++
                    }
                }
            }
        }

        @CircuitInject(DeveloperPortalScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): DeveloperPortalPresenter
        }
    }

@CircuitInject(DeveloperPortalScreen::class, AppScope::class)
@Composable
fun DeveloperPortalScreen(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    DevToolsScaffold(
        title = "Developer Portal",
        message = state.message,
        messageId = state.messageId,
        onBack = { state.eventSink(DeveloperPortalScreen.Event.GoBack) },
        modifier = modifier,
    ) { contentPaddingValues ->
        DeveloperPortalContent(
            state = state,
            modifier = Modifier.padding(contentPaddingValues),
        )
    }
}

@Composable
private fun DeveloperPortalContent(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    var showCleanTestDataDialog by remember { mutableStateOf(false) }

    val sections =
        listOf(
            PortalSection(
                title = "Simulators",
                tools =
                    listOf(
                        DevTool(
                            icon = Icons.Default.AddCircle,
                            title = "Alert Simulator",
                            description = "Create [TEST] alerts for different cities and conditions",
                            badge = if (state.testAlertCount > 0) "${state.testAlertCount} test" else null,
                            testTag = "devtool_alert_simulator",
                            onClick = { state.eventSink(DeveloperPortalScreen.Event.OpenAlertSimulator) },
                        ),
                        DevTool(
                            icon = Icons.Default.DateRange,
                            title = "History Simulator",
                            description = "Generate test alert history with custom date ranges",
                            badge = if (state.historyCount > 0) "${state.historyCount} entries" else null,
                            testTag = "devtool_history_simulator",
                            onClick = { state.eventSink(DeveloperPortalScreen.Event.OpenHistorySimulator) },
                        ),
                    ),
            ),
            PortalSection(
                title = "Diagnostics",
                tools =
                    listOf(
                        DevTool(
                            icon = Icons.Default.Notifications,
                            title = "Notification Tester",
                            description = "Check permissions, post test notifications, and verify snooze",
                            testTag = "devtool_notification_tester",
                            onClick = { state.eventSink(DeveloperPortalScreen.Event.OpenNotificationTester) },
                        ),
                        DevTool(
                            icon = Icons.Default.Build,
                            title = "WorkManager Tester",
                            description = "Trigger, reschedule, and monitor background workers",
                            testTag = "devtool_work_manager_tester",
                            onClick = { state.eventSink(DeveloperPortalScreen.Event.OpenWorkerTester) },
                        ),
                    ),
            ),
            PortalSection(
                title = "Data & State",
                tools =
                    listOf(
                        DevTool(
                            icon = Icons.AutoMirrored.Filled.List,
                            title = "Database Inspector",
                            description = "View accurate DB stats, sample rows, and export a snapshot",
                            testTag = "devtool_database_inspector",
                            onClick = { state.eventSink(DeveloperPortalScreen.Event.OpenDatabaseInspector) },
                        ),
                        DevTool(
                            icon = Icons.Default.Settings,
                            title = "State Management",
                            description = "Edit preferences and API keys, and clear cached data",
                            testTag = "devtool_state_management",
                            onClick = { state.eventSink(DeveloperPortalScreen.Event.OpenStateManagement) },
                        ),
                    ),
            ),
        )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(MaterialTheme.dimensions.horizontalScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PortalHeaderCard(
                state = state,
                onCleanTestDataClick = { showCleanTestDataDialog = true },
                onRefresh = { state.eventSink(DeveloperPortalScreen.Event.RefreshStats) },
            )
        }

        sections.forEach { section ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                )
            }
            items(section.tools, key = { it.title }) { tool ->
                DevToolCard(tool = tool)
            }
        }
    }

    if (showCleanTestDataDialog) {
        ConfirmActionDialog(
            title = "Clean up test data?",
            message =
                "This deletes:\n" +
                    "• ${state.testAlertCount} test alert(s) marked [TEST]\n" +
                    "• all ${state.historyCount} history entr${if (state.historyCount == 1) "y" else "ies"}\n" +
                    "• ${state.forecastCacheCount} cached forecast(s)\n\n" +
                    "This is an internal debug build, so history is test data. Real user data does not exist here.",
            confirmLabel = "Clean Up",
            onConfirm = {
                showCleanTestDataDialog = false
                state.eventSink(DeveloperPortalScreen.Event.CleanTestData)
            },
            onDismiss = { showCleanTestDataDialog = false },
        )
    }
}

@Composable
private fun PortalHeaderCard(
    state: DeveloperPortalScreen.State,
    onCleanTestDataClick: () -> Unit,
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
                text = "Build & Test Data",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            InfoRow(label = "Version", value = state.appVersion.ifBlank { "—" })
            InfoRow(label = "Commit", value = state.gitCommitHash.ifBlank { "—" })
            InfoRow(label = "Build Variant", value = state.buildVariant.ifBlank { "—" })
            InfoRow(label = "Test Alerts", value = state.testAlertCount.toString())
            InfoRow(label = "History", value = state.historyCount.toString())
            InfoRow(label = "Forecast Cache", value = state.forecastCacheCount.toString())

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Refresh Stats")
                }
                OutlinedButton(
                    onClick = onCleanTestDataClick,
                    modifier = Modifier.fillMaxWidth().testTag("clean_test_data"),
                    enabled = state.testAlertCount > 0 || state.historyCount > 0 || state.forecastCacheCount > 0,
                ) {
                    Text("Clean Test Data", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun DevToolCard(
    tool: DevTool,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = tool.onClick,
        modifier = modifier.fillMaxWidth().testTag(tool.testTag),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = tool.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = tool.description,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tool.badge != null) {
                Text(
                    text = tool.badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private data class PortalSection(
    val title: String,
    val tools: List<DevTool>,
)

private data class DevTool(
    val icon: ImageVector,
    val title: String,
    val description: String,
    val testTag: String,
    val badge: String? = null,
    val onClick: () -> Unit,
)

@Preview(showBackground = true, name = "Light Mode")
@Preview(
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
    name = "Dark Mode",
)
@Composable
fun DeveloperPortalScreenPreview() {
    val sampleState =
        DeveloperPortalScreen.State(
            appVersion = "v2.20",
            gitCommitHash = "af06fe9",
            buildVariant = "internal debug",
            testAlertCount = 3,
            historyCount = 25,
            forecastCacheCount = 4,
            eventSink = {},
        )
    WeatherAlertAppTheme {
        DeveloperPortalScreen(state = sampleState)
    }
}
