package dev.hossain.weatheralert.ui.devtools

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.screen.Screen
import com.slack.circuit.serialization.CircuitSerializable
import com.slack.circuitx.effects.LaunchedImpressionEffect
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.notification.NOTIFICATION_CHANNEL_ID
import dev.hossain.weatheralert.notification.SnoozeAlertReceiver
import dev.hossain.weatheralert.notification.createAppNotificationChannel
import dev.hossain.weatheralert.notification.debugNotification
import dev.hossain.weatheralert.notification.debugSnooze
import dev.hossain.weatheralert.notification.triggerNotification
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.hossain.weatheralert.util.Analytics
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Developer tool for testing weather alert notifications and snooze behavior.
 *
 * Shows notification permission/channel diagnostics, posts test notifications bound to an
 * existing alert, and verifies snooze actions by checking the resulting database state.
 */
@CircuitSerializable(AppScope::class)
data object NotificationTesterScreen : Screen {
    data class State(
        val diagnostics: NotificationDiagnostics = NotificationDiagnostics(),
        val alertChoices: List<AlertChoice> = emptyList(),
        val message: String? = null,
        val messageId: Long = 0L,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data object RefreshDiagnostics : Event

        data object RefreshAlerts : Event

        data class SendTestNotification(
            val alertId: Long,
            val alertCategory: WeatherAlertCategory,
            val cityName: String,
            val currentValue: Int,
            val thresholdValue: Int,
            val reminderNotes: String,
        ) : Event

        data class TestSnooze(
            val alertId: Long,
            val snoozeDuration: String,
        ) : Event

        data object SendDebugPreset : Event
    }
}

data class NotificationDiagnostics(
    val permissionGranted: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val channelExists: Boolean = false,
    val channelImportance: Int = NotificationManager.IMPORTANCE_NONE,
    val channelImportanceLabel: String = "Unknown",
)

data class AlertChoice(
    val id: Long,
    val label: String,
)

@AssistedInject
class NotificationTesterPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val context: Context,
        private val repository: DevToolsRepository,
    ) : Presenter<NotificationTesterScreen.State> {
        @Composable
        override fun present(): NotificationTesterScreen.State {
            val scope = rememberCoroutineScope()

            var diagnostics by remember { mutableStateOf(NotificationDiagnostics()) }
            var alertChoices by remember { mutableStateOf<List<AlertChoice>>(emptyList()) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageId by remember { mutableLongStateOf(0L) }
            var refreshTrigger by remember { mutableIntStateOf(0) }

            fun postMessage(text: String) {
                message = text
                messageId++
            }

            fun refreshDiagnostics(): NotificationDiagnostics {
                val current = computeNotificationDiagnostics(context)
                diagnostics = current
                return current
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(NotificationTesterScreen::class)
                Timber.tag("DevPortal").d("Notification Tester opened")
            }

            LaunchedEffect(refreshTrigger) {
                refreshDiagnostics()
                runCatching { repository.getAllAlerts() }
                    .onSuccess { alerts ->
                        alertChoices =
                            alerts.map { userCityAlert ->
                                AlertChoice(
                                    id = userCityAlert.alert.id,
                                    label =
                                        "#${userCityAlert.alert.id} ${userCityAlert.city.cityName} • " +
                                            alertCategoryLabel(userCityAlert.alert.alertCategory),
                                )
                            }
                    }.onFailure {
                        Timber.tag("DevPortal").e(it, "Failed to load alerts for notification selection")
                        postMessage("Failed to load alerts: ${it.message}")
                    }
            }

            fun ensureNotificationReady(): Boolean {
                var current = refreshDiagnostics()
                if (!current.permissionGranted) {
                    postMessage("Notification permission is not granted. Tap 'Request permission' first.")
                    return false
                }
                if (!current.notificationsEnabled) {
                    postMessage("Notifications are disabled for this app in system settings.")
                    return false
                }
                if (!current.channelExists) {
                    createAppNotificationChannel(context)
                    current = refreshDiagnostics()
                }
                if (!current.channelExists) {
                    postMessage("Alert notification channel is missing. Open notification settings.")
                    return false
                }
                if (current.channelImportance == NotificationManager.IMPORTANCE_NONE) {
                    postMessage("Alert notification channel is blocked. Enable it in notification settings.")
                    return false
                }
                return true
            }

            return NotificationTesterScreen.State(
                diagnostics = diagnostics,
                alertChoices = alertChoices,
                message = message,
                messageId = messageId,
            ) { event ->
                when (event) {
                    NotificationTesterScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    NotificationTesterScreen.Event.RefreshDiagnostics -> {
                        refreshDiagnostics()
                    }

                    NotificationTesterScreen.Event.RefreshAlerts -> {
                        refreshTrigger++
                    }

                    is NotificationTesterScreen.Event.SendTestNotification -> {
                        if (ensureNotificationReady()) {
                            scope.launch {
                                val alert =
                                    runCatching { repository.getAlertById(event.alertId) }.getOrNull()
                                if (alert == null) {
                                    postMessage(
                                        "Alert #${event.alertId} not found. Select an existing alert or create one in Alert Simulator.",
                                    )
                                    return@launch
                                }
                                runCatching {
                                    triggerNotification(
                                        context = context,
                                        userAlertId = event.alertId,
                                        notificationTag = "dev_portal_test_${event.alertId}",
                                        alertCategory = event.alertCategory,
                                        currentValue = event.currentValue.toDouble(),
                                        thresholdValue = event.thresholdValue.toFloat(),
                                        cityName = event.cityName.ifBlank { alert.city.cityName },
                                        reminderNotes = event.reminderNotes,
                                    )
                                }.onSuccess {
                                    Timber.tag("DevPortal").d("Posted test notification for alert #${event.alertId}")
                                    postMessage("Notification posted for alert #${event.alertId}. Check the notification drawer.")
                                }.onFailure {
                                    Timber.tag("DevPortal").e(it, "Failed to post test notification")
                                    postMessage("Failed to post notification: ${it.message}")
                                }
                            }
                        }
                    }

                    is NotificationTesterScreen.Event.TestSnooze -> {
                        scope.launch {
                            val before = runCatching { repository.getAlertById(event.alertId) }.getOrNull()
                            if (before == null) {
                                postMessage("Alert #${event.alertId} not found — snooze not applied.")
                                return@launch
                            }
                            val previousSnooze = before.alert.snoozedUntil
                            Timber.tag("DevPortal").d("Testing snooze: alertId=${event.alertId}, duration=${event.snoozeDuration}")
                            debugSnooze(
                                context = context,
                                alertId = event.alertId,
                                snoozeDuration = event.snoozeDuration,
                            )

                            // Poll briefly for the BroadcastReceiver to persist the snooze update.
                            var updatedSnooze: Long? = null
                            for (attempt in 0 until 10) {
                                delay(150)
                                val current = runCatching { repository.getAlertById(event.alertId) }.getOrNull()
                                val snoozedUntil = current?.alert?.snoozedUntil
                                if (snoozedUntil != null && snoozedUntil != previousSnooze && snoozedUntil > System.currentTimeMillis()) {
                                    updatedSnooze = snoozedUntil
                                    break
                                }
                            }
                            val snoozedUntil = updatedSnooze
                            if (snoozedUntil != null) {
                                postMessage("Alert #${event.alertId} snoozed until ${formatDate(snoozedUntil)}")
                            } else {
                                postMessage("Snooze was not applied to alert #${event.alertId}. Check logs for details.")
                            }
                        }
                    }

                    NotificationTesterScreen.Event.SendDebugPreset -> {
                        if (ensureNotificationReady()) {
                            runCatching { debugNotification(context) }
                                .onSuccess { postMessage("Debug preset notification posted.") }
                                .onFailure { postMessage("Failed to post debug notification: ${it.message}") }
                        }
                    }
                }
            }
        }

        @CircuitInject(NotificationTesterScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): NotificationTesterPresenter
        }
    }

private fun computeNotificationDiagnostics(context: Context): NotificationDiagnostics {
    val permissionGranted =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val channel = notificationManager.getNotificationChannel(NOTIFICATION_CHANNEL_ID)
    val importance = channel?.importance ?: NotificationManager.IMPORTANCE_NONE
    val importanceLabel =
        when (importance) {
            NotificationManager.IMPORTANCE_HIGH -> "High"
            NotificationManager.IMPORTANCE_DEFAULT -> "Default"
            NotificationManager.IMPORTANCE_LOW -> "Low"
            NotificationManager.IMPORTANCE_MIN -> "Min"
            NotificationManager.IMPORTANCE_NONE -> "None"
            else -> "Unknown"
        }

    return NotificationDiagnostics(
        permissionGranted = permissionGranted,
        notificationsEnabled = notificationsEnabled,
        channelExists = channel != null,
        channelImportance = importance,
        channelImportanceLabel = importanceLabel,
    )
}

@CircuitInject(NotificationTesterScreen::class, AppScope::class)
@Composable
fun NotificationTesterScreen(
    state: NotificationTesterScreen.State,
    modifier: Modifier = Modifier,
) {
    DevToolsScaffold(
        title = "Notification Tester",
        message = state.message,
        messageId = state.messageId,
        onBack = { state.eventSink(NotificationTesterScreen.Event.GoBack) },
        modifier = modifier,
    ) { contentPaddingValues ->
        NotificationTesterContent(
            state = state,
            modifier =
                Modifier
                    .padding(contentPaddingValues)
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding),
        )
    }
}

@Composable
private fun NotificationTesterContent(
    state: NotificationTesterScreen.State,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            // Refresh so the UI reflects the granted/denied result.
            state.eventSink(NotificationTesterScreen.Event.RefreshDiagnostics)
        }

    // Form state
    var alertCategory by remember { mutableStateOf(WeatherAlertCategory.SNOW_FALL) }
    var cityName by remember { mutableStateOf("Toronto") }
    var currentValue by remember { mutableIntStateOf(30) }
    var thresholdValue by remember { mutableIntStateOf(15) }
    var reminderNotes by remember { mutableStateOf("* Charge batteries\n* Check tire pressure\n* Order Groceries") }
    var snoozeDuration by remember { mutableStateOf(SnoozeAlertReceiver.SNOOZE_TOMORROW) }
    var alertIdText by remember { mutableStateOf("") }

    LaunchedEffect(state.alertChoices) {
        if (state.alertChoices.isNotEmpty()) {
            val enteredId = alertIdText.toLongOrNull()
            if (enteredId == null || state.alertChoices.none { it.id == enteredId }) {
                alertIdText =
                    state.alertChoices
                        .first()
                        .id
                        .toString()
            }
        } else if (alertIdText.isBlank()) {
            alertIdText = "1"
        }
    }
    val parsedAlertId = alertIdText.toLongOrNull()
    val selectedAlertExists = parsedAlertId != null && state.alertChoices.any { it.id == parsedAlertId }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        NotificationDiagnosticsCard(
            diagnostics = state.diagnostics,
            onRequestPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onOpenSettings = {
                val intent =
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.startActivity(intent)
            },
            onRefresh = { state.eventSink(NotificationTesterScreen.Event.RefreshDiagnostics) },
        )

        PresetsCard(
            onSnowPreset = {
                alertCategory = WeatherAlertCategory.SNOW_FALL
                cityName = "Toronto"
                currentValue = 30
                thresholdValue = 15
                reminderNotes = "* Charge batteries\n* Check tire pressure"
            },
            onRainPreset = {
                alertCategory = WeatherAlertCategory.RAIN_FALL
                cityName = "Seattle"
                currentValue = 45
                thresholdValue = 25
                reminderNotes = "* Bring umbrella\n* Check windows"
            },
            onHighSnowPreset = {
                alertCategory = WeatherAlertCategory.SNOW_FALL
                cityName = "Buffalo"
                currentValue = 75
                thresholdValue = 10
                reminderNotes = ""
            },
            onNoNotesPreset = { reminderNotes = "" },
        )

        CustomConfigurationCard(
            alertCategory = alertCategory,
            onCategorySelected = { alertCategory = it },
            cityName = cityName,
            onCityNameChanged = { cityName = it },
            currentValue = currentValue,
            onCurrentValueChanged = { currentValue = it },
            thresholdValue = thresholdValue,
            onThresholdValueChanged = { thresholdValue = it },
            reminderNotes = reminderNotes,
            onReminderNotesChanged = { reminderNotes = it },
        )

        ActionsCard(
            state = state,
            parsedAlertId = parsedAlertId,
            selectedAlertExists = selectedAlertExists,
            alertIdText = alertIdText,
            onAlertIdChanged = { alertIdText = it.filter { char -> char.isDigit() } },
            snoozeDuration = snoozeDuration,
            onSnoozeDurationSelected = { snoozeDuration = it },
            onSendNotification = {
                parsedAlertId?.let { alertId ->
                    state.eventSink(
                        NotificationTesterScreen.Event.SendTestNotification(
                            alertId = alertId,
                            alertCategory = alertCategory,
                            cityName = cityName,
                            currentValue = currentValue,
                            thresholdValue = thresholdValue,
                            reminderNotes = reminderNotes,
                        ),
                    )
                }
            },
            onTestSnooze = {
                parsedAlertId?.let { alertId ->
                    state.eventSink(NotificationTesterScreen.Event.TestSnooze(alertId, snoozeDuration))
                }
            },
            onSendDebugPreset = { state.eventSink(NotificationTesterScreen.Event.SendDebugPreset) },
        )
    }
}

@Composable
private fun NotificationDiagnosticsCard(
    diagnostics: NotificationDiagnostics,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Notification Diagnostics",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            DiagnosticStatusRow(
                label = "Notification permission",
                value = if (diagnostics.permissionGranted) "Granted" else "Not granted",
                isOk = diagnostics.permissionGranted,
            )
            DiagnosticStatusRow(
                label = "App notifications",
                value = if (diagnostics.notificationsEnabled) "Enabled" else "Disabled",
                isOk = diagnostics.notificationsEnabled,
            )
            val channelBlocked =
                diagnostics.channelExists && diagnostics.channelImportance == NotificationManager.IMPORTANCE_NONE
            DiagnosticStatusRow(
                label = "Alert channel",
                value =
                    when {
                        !diagnostics.channelExists -> "Not created"
                        channelBlocked -> "Blocked"
                        else -> "Present (${diagnostics.channelImportanceLabel})"
                    },
                isOk = diagnostics.channelExists && !channelBlocked,
            )

            if (channelBlocked) {
                Text(
                    text = "The alert notification channel is blocked in system settings. Re-enable it before testing notifications.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (!diagnostics.permissionGranted) {
                Text(
                    text = "Notification permission is required on Android 13+ before test notifications can be displayed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Request permission")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Settings")
                }
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Refresh")
                }
            }
        }
    }
}

@Composable
private fun DiagnosticStatusRow(
    label: String,
    value: String,
    isOk: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PresetsCard(
    onSnowPreset: () -> Unit,
    onRainPreset: () -> Unit,
    onHighSnowPreset: () -> Unit,
    onNoNotesPreset: () -> Unit,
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
                text = "Quick Presets",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Presets fill the form below; tap 'Send Test Notification' to post it",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onSnowPreset, modifier = Modifier.weight(1f)) {
                    Text("Snow Alert", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = onRainPreset, modifier = Modifier.weight(1f)) {
                    Text("Rain Alert", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onHighSnowPreset, modifier = Modifier.weight(1f)) {
                    Text("High Snow", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = onNoNotesPreset, modifier = Modifier.weight(1f)) {
                    Text("No Notes", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun CustomConfigurationCard(
    alertCategory: WeatherAlertCategory,
    onCategorySelected: (WeatherAlertCategory) -> Unit,
    cityName: String,
    onCityNameChanged: (String) -> Unit,
    currentValue: Int,
    onCurrentValueChanged: (Int) -> Unit,
    thresholdValue: Int,
    onThresholdValueChanged: (Int) -> Unit,
    reminderNotes: String,
    onReminderNotesChanged: (String) -> Unit,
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
                text = "Custom Configuration",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            AlertCategoryDropdown(
                selectedCategory = alertCategory,
                onCategorySelected = onCategorySelected,
            )

            OutlinedTextField(
                value = cityName,
                onValueChange = onCityNameChanged,
                label = { Text("City Name") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            Column {
                Text(
                    text = "Current Value: ${currentValue}mm",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = currentValue.toFloat(),
                    onValueChange = { onCurrentValueChanged(it.toInt()) },
                    valueRange = 0f..100f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column {
                Text(
                    text = "Threshold: ${thresholdValue}mm",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = thresholdValue.toFloat(),
                    onValueChange = { onThresholdValueChanged(it.toInt()) },
                    valueRange = 0f..50f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = reminderNotes,
                onValueChange = onReminderNotesChanged,
                label = { Text("Reminder Notes (Optional)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 5,
            )
        }
    }
}

@Composable
private fun ActionsCard(
    state: NotificationTesterScreen.State,
    parsedAlertId: Long?,
    selectedAlertExists: Boolean,
    alertIdText: String,
    onAlertIdChanged: (String) -> Unit,
    snoozeDuration: String,
    onSnoozeDurationSelected: (String) -> Unit,
    onSendNotification: () -> Unit,
    onTestSnooze: () -> Unit,
    onSendDebugPreset: () -> Unit,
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
                text = "Actions & Snooze Testing",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "Notification actions (Snooze 1 day / 1 week) and tap-to-open target this alert ID.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (state.alertChoices.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.alertChoices.forEach { choice ->
                        FilterChip(
                            selected = alertIdText == choice.id.toString(),
                            onClick = { onAlertIdChanged(choice.id.toString()) },
                            label = { Text(choice.label) },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = alertIdText,
                onValueChange = onAlertIdChanged,
                label = { Text("Alert ID") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = parsedAlertId != null && !selectedAlertExists,
                supportingText = {
                    when {
                        state.alertChoices.isEmpty() -> Text("No alerts exist yet. Create one in Alert Simulator first.")
                        parsedAlertId == null -> Text("Enter a numeric alert ID")
                        !selectedAlertExists -> Text("Alert #$parsedAlertId not found in database")
                        else -> Text("Alert #$parsedAlertId exists in database")
                    }
                },
            )

            SnoozeDurationDropdown(
                selectedDuration = snoozeDuration,
                onDurationSelected = onSnoozeDurationSelected,
            )

            Button(
                onClick = onSendNotification,
                modifier = Modifier.fillMaxWidth(),
                enabled = state.diagnostics.permissionGranted && selectedAlertExists,
            ) {
                Text("Send Test Notification")
            }

            OutlinedButton(
                onClick = onTestSnooze,
                modifier = Modifier.fillMaxWidth(),
                enabled = selectedAlertExists,
            ) {
                Text("Test Snooze (Alert #${parsedAlertId ?: "?"})")
            }

            OutlinedButton(
                onClick = onSendDebugPreset,
                modifier = Modifier.fillMaxWidth(),
                enabled = state.diagnostics.permissionGranted,
            ) {
                Text("Send Debug Preset")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnoozeDurationDropdown(
    selectedDuration: String,
    onDurationSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    val durationOptions =
        mapOf(
            SnoozeAlertReceiver.SNOOZE_1_HOUR to "1 Hour",
            SnoozeAlertReceiver.SNOOZE_3_HOURS to "3 Hours",
            SnoozeAlertReceiver.SNOOZE_1_DAY to "1 Day",
            SnoozeAlertReceiver.SNOOZE_TOMORROW to "Tomorrow (8 AM)",
            SnoozeAlertReceiver.SNOOZE_1_WEEK to "1 Week",
        )

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = durationOptions[selectedDuration] ?: "Unknown",
            onValueChange = {},
            readOnly = true,
            label = { Text("Snooze Duration") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            durationOptions.forEach { (key, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onDurationSelected(key)
                        expanded = false
                    },
                )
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
fun NotificationTesterScreenPreview() {
    val sampleState =
        NotificationTesterScreen.State(
            diagnostics =
                NotificationDiagnostics(
                    permissionGranted = true,
                    notificationsEnabled = true,
                    channelExists = true,
                    channelImportance = NotificationManager.IMPORTANCE_HIGH,
                    channelImportanceLabel = "High",
                ),
            alertChoices =
                listOf(
                    AlertChoice(1, "#1 Toronto • Snow"),
                    AlertChoice(2, "#2 Seattle • Rain"),
                ),
            eventSink = {},
        )
    WeatherAlertAppTheme {
        NotificationTesterScreen(state = sampleState)
    }
}
