package dev.hossain.weatheralert.ui.devtools

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.screen.Screen
import com.slack.circuit.serialization.CircuitSerializable
import com.slack.circuitx.effects.LaunchedImpressionEffect
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.hossain.weatheralert.util.Analytics
import dev.hossain.weatheralert.work.DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS
import dev.hossain.weatheralert.work.WEATHER_CHECKER_WORKER_DEBUG_ID
import dev.hossain.weatheralert.work.WEATHER_CHECKER_WORKER_ID
import dev.hossain.weatheralert.work.scheduleOneTimeWeatherAlertWorkerDebug
import dev.hossain.weatheralert.work.scheduleWeatherAlertsWork
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.launch
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Developer tool for testing WorkManager background workers.
 *
 * Observes the periodic and one-time debug weather-check workers via WorkManager Flows
 * (no main-thread polling), lets developers trigger/reschedule/cancel work, and shows
 * worker state, attempts, tags, stop reason, and schedule details.
 */
@CircuitSerializable(AppScope::class)
data object WorkerTesterScreen : Screen {
    data class State(
        val updateIntervalHours: Long = DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS,
        val lastCheckTime: Long = 0L,
        val periodicWorker: WorkerInfoUi? = null,
        val debugWorker: WorkerInfoUi? = null,
        val message: String? = null,
        val messageId: Long = 0L,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data object RunWeatherCheckNow : Event

        data object ReschedulePeriodicWorker : Event

        data object CancelAllWorkers : Event
    }
}

data class WorkerInfoUi(
    val idShort: String,
    val state: String,
    val runAttemptCount: Int,
    val tags: List<String>,
    val stopReason: Int? = null,
    val isFinished: Boolean = false,
    val nextScheduleTimeMillis: Long? = null,
)

private fun WorkInfo.toUi(): WorkerInfoUi =
    WorkerInfoUi(
        idShort = id.toString().take(16) + "...",
        state = state.name,
        runAttemptCount = runAttemptCount,
        tags = tags.take(3),
        stopReason = if (state == WorkInfo.State.FAILED || state == WorkInfo.State.CANCELLED) stopReason else null,
        isFinished = state.isFinished,
        nextScheduleTimeMillis = nextScheduleTimeMillis.takeIf { it > 0 },
    )

@AssistedInject
class WorkerTesterPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val context: Context,
        private val preferencesManager: PreferencesManager,
    ) : Presenter<WorkerTesterScreen.State> {
        @Composable
        override fun present(): WorkerTesterScreen.State {
            val scope = rememberCoroutineScope()
            val workManager = remember { WorkManager.getInstance(context) }

            val periodicWorkInfos by
                remember {
                    workManager.getWorkInfosForUniqueWorkFlow(WEATHER_CHECKER_WORKER_ID)
                }.collectAsState(initial = emptyList())
            val debugWorkInfos by
                remember {
                    workManager.getWorkInfosForUniqueWorkFlow(WEATHER_CHECKER_WORKER_DEBUG_ID)
                }.collectAsState(initial = emptyList())

            val updateIntervalHours by preferencesManager.preferredUpdateInterval.collectAsState(
                initial = DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS,
            )
            val lastCheckTime by preferencesManager.lastWeatherCheckTime.collectAsState(initial = 0L)

            var message by remember { mutableStateOf<String?>(null) }
            var messageId by remember { mutableLongStateOf(0L) }

            fun postMessage(text: String) {
                message = text
                messageId++
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(WorkerTesterScreen::class)
                Timber.tag("DevPortal").d("Worker Tester opened")
            }

            return WorkerTesterScreen.State(
                updateIntervalHours = updateIntervalHours,
                lastCheckTime = lastCheckTime,
                periodicWorker = periodicWorkInfos.firstOrNull()?.toUi(),
                debugWorker = debugWorkInfos.firstOrNull()?.toUi(),
                message = message,
                messageId = messageId,
            ) { event ->
                when (event) {
                    WorkerTesterScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    WorkerTesterScreen.Event.RunWeatherCheckNow -> {
                        scope.launch {
                            runCatching {
                                Timber.tag("DevPortal").d("Running one-time weather check worker")
                                scheduleOneTimeWeatherAlertWorkerDebug(context)
                            }.onSuccess {
                                postMessage("One-time weather check scheduled (needs network, battery not low)")
                            }.onFailure {
                                Timber.tag("DevPortal").e(it, "Failed to schedule one-time worker")
                                postMessage("Failed to schedule worker: ${it.message}")
                            }
                        }
                    }

                    WorkerTesterScreen.Event.ReschedulePeriodicWorker -> {
                        scope.launch {
                            runCatching {
                                Timber.tag("DevPortal").d("Rescheduling periodic weather check worker ($updateIntervalHours h)")
                                scheduleWeatherAlertsWork(context, updateIntervalHours)
                            }.onSuccess {
                                postMessage("Periodic worker rescheduled every $updateIntervalHours hours")
                            }.onFailure {
                                Timber.tag("DevPortal").e(it, "Failed to reschedule periodic worker")
                                postMessage("Failed to reschedule worker: ${it.message}")
                            }
                        }
                    }

                    WorkerTesterScreen.Event.CancelAllWorkers -> {
                        scope.launch {
                            runCatching {
                                Timber.tag("DevPortal").d("Cancelling all weather check workers")
                                workManager.cancelUniqueWork(WEATHER_CHECKER_WORKER_ID)
                                workManager.cancelUniqueWork(WEATHER_CHECKER_WORKER_DEBUG_ID)
                            }.onSuccess {
                                postMessage("Cancelled periodic and debug workers")
                            }.onFailure {
                                Timber.tag("DevPortal").e(it, "Failed to cancel workers")
                                postMessage("Failed to cancel workers: ${it.message}")
                            }
                        }
                    }
                }
            }
        }

        @CircuitInject(WorkerTesterScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): WorkerTesterPresenter
        }
    }

@CircuitInject(WorkerTesterScreen::class, AppScope::class)
@Composable
fun WorkerTesterScreen(
    state: WorkerTesterScreen.State,
    modifier: Modifier = Modifier,
) {
    DevToolsScaffold(
        title = "WorkManager Tester",
        message = state.message,
        messageId = state.messageId,
        onBack = { state.eventSink(WorkerTesterScreen.Event.GoBack) },
        modifier = modifier,
    ) { contentPaddingValues ->
        WorkerTesterContent(
            state = state,
            modifier =
                Modifier
                    .padding(contentPaddingValues)
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding),
        )
    }
}

@Composable
private fun WorkerTesterContent(
    state: WorkerTesterScreen.State,
    modifier: Modifier = Modifier,
) {
    var showCancelDialog by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        WorkerStatusCard(state = state)
        ActionButtonsCard(
            onRunNow = { state.eventSink(WorkerTesterScreen.Event.RunWeatherCheckNow) },
            onReschedule = { state.eventSink(WorkerTesterScreen.Event.ReschedulePeriodicWorker) },
            onCancelRequested = { showCancelDialog = true },
        )
        WorkerDetailsCard(state = state)
    }

    if (showCancelDialog) {
        ConfirmActionDialog(
            title = "Cancel all weather check workers?",
            message =
                "This will cancel the scheduled periodic weather check and any running debug worker. " +
                    "Periodic checks will not resume until the app reschedules them (for example on next launch or interval change).",
            confirmLabel = "Cancel Workers",
            onConfirm = {
                showCancelDialog = false
                state.eventSink(WorkerTesterScreen.Event.CancelAllWorkers)
            },
            onDismiss = { showCancelDialog = false },
        )
    }
}

@Composable
private fun WorkerStatusCard(
    state: WorkerTesterScreen.State,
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
                text = "Worker Status",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            InfoRow(label = "Schedule", value = "Every ${state.updateIntervalHours} hours")
            InfoRow(
                label = "Last Execution",
                value = if (state.lastCheckTime > 0) formatTimestamp(state.lastCheckTime) else "Never",
            )
            InfoRow(
                label = "Periodic Worker",
                value = state.periodicWorker?.state ?: "Not Scheduled",
            )
            InfoRow(
                label = "Debug Worker",
                value = state.debugWorker?.state ?: "Not Running",
            )

            val nextRun = state.periodicWorker?.nextScheduleTimeMillis
            if (nextRun != null && nextRun > 0) {
                InfoRow(label = "Next run", value = formatDateTime(nextRun))
            } else if (state.periodicWorker?.state == WorkInfo.State.ENQUEUED.name) {
                val estimate = calculateNextRunEstimate(state.lastCheckTime, state.updateIntervalHours)
                InfoRow(label = "Next run (est.)", value = formatDateTime(estimate))
            }

            if (state.periodicWorker?.state == WorkInfo.State.ENQUEUED.name) {
                Text(
                    text = "Constraints: network connected, battery not low. If unmet, work stays ENQUEUED.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ActionButtonsCard(
    onRunNow: () -> Unit,
    onReschedule: () -> Unit,
    onCancelRequested: () -> Unit,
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
                text = "Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Button(
                onClick = onRunNow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Run Weather Check Now")
            }

            OutlinedButton(
                onClick = onReschedule,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reschedule Periodic Worker")
            }

            OutlinedButton(
                onClick = onCancelRequested,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancel All Workers", color = MaterialTheme.colorScheme.error)
            }

            Text(
                text = "Status updates automatically via WorkManager Flow. Detailed logs: adb logcat -s Worker-TAG DevPortal",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WorkerDetailsCard(
    state: WorkerTesterScreen.State,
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
                text = "Worker Details",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            WorkerInfoSection(title = "Periodic Worker", info = state.periodicWorker, emptyLabel = "Not scheduled")
            Spacer(modifier = Modifier.height(4.dp))
            WorkerInfoSection(title = "Debug Worker", info = state.debugWorker, emptyLabel = "Not running")
        }
    }
}

@Composable
private fun WorkerInfoSection(
    title: String,
    info: WorkerInfoUi?,
    emptyLabel: String,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )

    if (info != null) {
        InfoRow(label = "ID", value = info.idShort)
        InfoRow(label = "State", value = info.state)
        InfoRow(label = "Run Attempt", value = info.runAttemptCount.toString())
        InfoRow(
            label = "Tags",
            value = info.tags.joinToString(", ").ifBlank { "(none)" },
        )
        info.stopReason?.let { reason ->
            InfoRow(label = "Stop Reason", value = reason.toString())
        }
        info.nextScheduleTimeMillis?.let { next ->
            InfoRow(label = "Next Schedule", value = formatDateTime(next))
        }
    } else {
        Text(
            text = emptyLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatDateTime(timestamp: Long): String = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun formatTimestamp(timestamp: Long): String {
    if (timestamp <= 0) return "Never"

    val now = System.currentTimeMillis()
    val diff = now - timestamp

    return when {
        diff < TimeUnit.MINUTES.toMillis(1) -> {
            "Just now"
        }

        diff < TimeUnit.HOURS.toMillis(1) -> {
            val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
            "$minutes minute${if (minutes != 1L) "s" else ""} ago"
        }

        diff < TimeUnit.DAYS.toMillis(1) -> {
            val hours = TimeUnit.MILLISECONDS.toHours(diff)
            "$hours hour${if (hours != 1L) "s" else ""} ago"
        }

        else -> {
            formatDateTime(timestamp)
        }
    }
}

private fun calculateNextRunEstimate(
    lastCheckTime: Long,
    intervalHours: Long,
): Long =
    if (lastCheckTime > 0) {
        maxOf(lastCheckTime + TimeUnit.HOURS.toMillis(intervalHours), System.currentTimeMillis())
    } else {
        System.currentTimeMillis() + TimeUnit.HOURS.toMillis(intervalHours)
    }

@Preview(showBackground = true, name = "Light Mode")
@Preview(
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
    name = "Dark Mode",
)
@Composable
fun WorkerTesterScreenPreview() {
    val sampleState =
        WorkerTesterScreen.State(
            updateIntervalHours = 12,
            lastCheckTime = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(2),
            periodicWorker =
                WorkerInfoUi(
                    idShort = "a1b2c3d4e5f6...",
                    state = "ENQUEUED",
                    runAttemptCount = 0,
                    tags = listOf("WeatherAlertWork"),
                    nextScheduleTimeMillis = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(10),
                ),
            eventSink = {},
        )
    WeatherAlertAppTheme {
        WorkerTesterScreen(state = sampleState)
    }
}
