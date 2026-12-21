package dev.hossain.weatheralert.ui.devtools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Standard scaffold for Developer Portal tool screens. Provides a consistent top app bar,
 * back navigation, snackbar host, and one-shot message display for presenter-emitted messages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevToolsScaffold(
    title: String,
    message: String?,
    messageId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(messageId) {
        if (messageId > 0 && !message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Go back",
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { contentPaddingValues ->
        content(contentPaddingValues)
    }
}

/**
 * Confirmation dialog used before destructive or surprising actions across Developer Portal tools.
 */
@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String = "Confirm",
    dismissLabel: String = "Cancel",
    isDestructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissLabel)
            }
        },
    )
}

/**
 * Simple dialog that displays a scrollable list of text lines (used for database data previews
 * instead of cramming multiline data into transient snackbars).
 */
@Composable
fun DataPreviewDialog(
    title: String,
    lines: List<String>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            if (lines.isEmpty()) {
                Text("No data available.")
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    lines.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

/**
 * A reusable component for displaying a label-value pair in developer tools screens.
 *
 * Labels and values each take half the available width; long values wrap and align to the end
 * instead of colliding with the label.
 */
@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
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
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Formats a timestamp in milliseconds to a human-readable date-time string.
 *
 * @param timestamp The timestamp in milliseconds since epoch
 * @return A formatted date-time string, or "N/A" if timestamp is 0
 */
fun formatDate(timestamp: Long): String {
    if (timestamp == 0L) return "N/A"
    val date = Date(timestamp)
    val format = SimpleDateFormat("MMM dd, yyyy HH:mm:ss", Locale.getDefault())
    return format.format(date)
}

/**
 * Formats a timestamp in milliseconds to a short date string in the pattern "MMM dd, HH:mm".
 *
 * @param timestamp The timestamp in milliseconds since epoch
 * @return A formatted short date-time string, or "N/A" if timestamp is 0
 */
fun formatDateShort(timestamp: Long): String {
    if (timestamp == 0L) return "N/A"
    val date = Date(timestamp)
    val format = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
    return format.format(date)
}

/**
 * Formats a byte count into a human-readable size string (B, KB, MB, GB) using 1024 as base.
 */
fun formatBytes(bytes: Long): String =
    when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
        else -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
    }

/**
 * Masks an API key for secure display in the UI.
 *
 * Shows only the last 4 characters, prefixed with `****`.
 * Examples:
 * - "abc123def456ghi789" -> "****i789"
 * - Short keys (< 8 chars) -> "****"
 * - Empty/blank keys -> "Not set"
 */
fun maskApiKey(apiKey: String): String =
    when {
        apiKey.isBlank() -> "Not set"
        apiKey.length < 8 -> "****"
        else -> "****${apiKey.takeLast(4)}"
    }

/**
 * Shared alert-category dropdown used by Alert Simulator and Notification Tester.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertCategoryDropdown(
    selectedCategory: WeatherAlertCategory,
    onCategorySelected: (WeatherAlertCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value =
                when (selectedCategory) {
                    WeatherAlertCategory.SNOW_FALL -> "Snow Fall"
                    WeatherAlertCategory.RAIN_FALL -> "Rain Fall"
                },
            onValueChange = {},
            readOnly = true,
            label = { Text("Alert Category") },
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
            WeatherAlertCategory.entries.forEach { category ->
                DropdownMenuItem(
                    text = { Text(categoryLabel(category)) },
                    onClick = {
                        onCategorySelected(category)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun categoryLabel(category: WeatherAlertCategory): String =
    when (category) {
        WeatherAlertCategory.SNOW_FALL -> "Snow Fall"
        WeatherAlertCategory.RAIN_FALL -> "Rain Fall"
    }

/**
 * Builds a label describing a [WeatherAlertCategory].
 */
fun alertCategoryLabel(category: WeatherAlertCategory): String =
    when (category) {
        WeatherAlertCategory.SNOW_FALL -> "Snow"
        WeatherAlertCategory.RAIN_FALL -> "Rain"
    }
