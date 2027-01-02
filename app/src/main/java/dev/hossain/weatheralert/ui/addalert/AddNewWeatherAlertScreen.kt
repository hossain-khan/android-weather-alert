package dev.hossain.weatheralert.ui.addalert

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType.Companion.PrimaryEditable
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.screen.Screen
import com.slack.circuit.serialization.CircuitSerializable
import com.slack.circuitx.effects.LaunchedImpressionEffect
import com.slack.eithernet.ApiResult
import com.visualcrossing.api.VisualCrossingService
import com.weatherapi.api.WeatherApiService
import dev.hossain.weatheralert.R
import dev.hossain.weatheralert.data.DEFAULT_RAIN_THRESHOLD
import dev.hossain.weatheralert.data.DEFAULT_SNOW_THRESHOLD
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.SaveAlertUseCase
import dev.hossain.weatheralert.data.SnackbarData
import dev.hossain.weatheralert.data.iconRes
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityDao
import dev.hossain.weatheralert.ui.addapikey.BringYourOwnApiKeyScreen
import dev.hossain.weatheralert.ui.serviceConfig
import dev.hossain.weatheralert.ui.settings.UserSettingsScreen
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.hossain.weatheralert.util.Analytics
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.tomorrow.api.TomorrowIoService
import kotlinx.coroutines.launch
import org.openweathermap.api.OpenWeatherService
import timber.log.Timber

@CircuitSerializable(AppScope::class)
data object AddNewWeatherAlertScreen : Screen {
    data class State(
        val selectedApiService: WeatherForecastService?,
        val citySuggestions: List<City>,
        val snowThreshold: Float,
        val rainThreshold: Float,
        val isAllInputValid: Boolean,
        val isApiCallInProgress: Boolean,
        val reminderNotes: String = "",
        val snackbarData: SnackbarData? = null,
        val showServicePickerSheet: Boolean = false,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data class SnowThresholdChanged(
            val value: Float,
        ) : Event

        data class RainThresholdChanged(
            val value: Float,
        ) : Event

        data class SaveSettingsClicked(
            val selectedAlertType: WeatherAlertCategory,
            val snowThreshold: Float,
            val rainThreshold: Float,
        ) : Event

        data class SearchQueryChanged(
            val query: String,
        ) : Event

        data class OnCitySelected(
            val city: City,
        ) : Event

        data class OnReminderNotesUpdated(
            val notes: String,
        ) : Event

        data object GoBack : Event

        data object ForecastServiceIconClicked : Event

        data object DismissServicePickerSheet : Event

        data class ForecastServiceSelected(
            val service: WeatherForecastService,
        ) : Event

        data object OpenSettingsFromPicker : Event
    }
}

@AssistedInject
class AddWeatherAlertPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val preferencesManager: PreferencesManager,
        private val cityDao: CityDao,
        private val saveAlertUseCase: SaveAlertUseCase,
        private val analytics: Analytics,
    ) : Presenter<AddNewWeatherAlertScreen.State> {
        @Composable
        override fun present(): AddNewWeatherAlertScreen.State {
            val scope = rememberCoroutineScope()
            val keyboardController = LocalSoftwareKeyboardController.current
            var updatedSnowThreshold by remember { mutableFloatStateOf(DEFAULT_SNOW_THRESHOLD) }
            var updatedRainThreshold by remember { mutableFloatStateOf(DEFAULT_RAIN_THRESHOLD) }
            var suggestions: List<City> by remember { mutableStateOf(emptyList()) }
            var isSaveButtonEnabled by remember { mutableStateOf(false) }
            var isApiCallInProgress by remember { mutableStateOf(false) }
            var selectedCity: City? by remember { mutableStateOf(null) }
            var selectedApiService by remember { mutableStateOf<WeatherForecastService?>(null) }
            var showServicePickerSheet by remember { mutableStateOf(false) }
            var snackbarData: SnackbarData? by remember { mutableStateOf(null) }
            var searchQuery by remember { mutableStateOf("") }
            // Reminder notes are user input: they must survive recomposition (city search, threshold
            // changes, provider updates). Previously this was a plain var that reset to "".
            var reminderNotes by remember { mutableStateOf("") }

            // One debounced collector for the whole screen: earlier code launched a new Room
            // flow collector per keystroke, so suggestions raced and collectors piled up.
            LaunchedEffect(Unit) {
                snapshotFlow { searchQuery }
                    .toCitySuggestions(cityDao)
                    .collect { suggestions = it }
            }

            LaunchedEffect(Unit) {
                preferencesManager.preferredWeatherForecastService.collect { service ->
                    Timber.d("Active weather service from preferences: $service")
                    selectedApiService = service
                }
            }

            LaunchedImpressionEffect {
                analytics.logScreenView(AddNewWeatherAlertScreen::class)
            }

            return AddNewWeatherAlertScreen.State(
                selectedApiService = selectedApiService,
                citySuggestions = suggestions,
                snowThreshold = updatedSnowThreshold,
                rainThreshold = updatedRainThreshold,
                isAllInputValid = isSaveButtonEnabled,
                isApiCallInProgress = isApiCallInProgress,
                reminderNotes = reminderNotes,
                snackbarData = snackbarData,
                showServicePickerSheet = showServicePickerSheet,
            ) { event ->
                when (event) {
                    is AddNewWeatherAlertScreen.Event.RainThresholdChanged -> {
                        updatedRainThreshold = event.value
                    }

                    is AddNewWeatherAlertScreen.Event.SnowThresholdChanged -> {
                        updatedSnowThreshold = event.value
                    }

                    is AddNewWeatherAlertScreen.Event.SaveSettingsClicked -> {
                        Timber.d("Save settings clicked: snow=${event.snowThreshold}, rain=${event.rainThreshold}")
                        isApiCallInProgress = true
                        isSaveButtonEnabled = false

                        scope.launch {
                            val city = selectedCity
                            if (city == null) {
                                Timber.w("Save requested without a selected city")
                                isApiCallInProgress = false
                                isSaveButtonEnabled = true
                                snackbarData = SnackbarData("Please pick a city from the suggestions first.") {}
                                return@launch
                            }

                            val outcome =
                                saveAlertUseCase.save(
                                    city = city,
                                    alertCategory = event.selectedAlertType,
                                    threshold =
                                        when (event.selectedAlertType) {
                                            WeatherAlertCategory.SNOW_FALL -> event.snowThreshold
                                            WeatherAlertCategory.RAIN_FALL -> event.rainThreshold
                                        },
                                    notes = reminderNotes,
                                )

                            when (outcome) {
                                SaveAlertUseCase.Outcome.Success -> {
                                    // Alert persisted and its first forecast cached - back to the list.
                                    navigator.pop()
                                }

                                is SaveAlertUseCase.Outcome.ForecastFailure -> {
                                    isApiCallInProgress = false
                                    isSaveButtonEnabled = true
                                    snackbarData = saveFailureSnackbar(outcome.failure, selectedApiService)
                                }

                                SaveAlertUseCase.Outcome.UnexpectedError -> {
                                    isApiCallInProgress = false
                                    isSaveButtonEnabled = true
                                    snackbarData =
                                        SnackbarData(message = "Failed to save alert settings. Please try again later.") {}
                                }
                            }
                        }
                    }

                    is AddNewWeatherAlertScreen.Event.SearchQueryChanged -> {
                        searchQuery = event.query
                    }

                    is AddNewWeatherAlertScreen.Event.OnCitySelected -> {
                        Timber.d("Selected city: ${event.city}")
                        selectedCity = event.city
                        isSaveButtonEnabled = true
                        snackbarData = null
                        // Selection closes the dropdown; clear the query so suggestions empty out.
                        searchQuery = ""

                        // Hide the on-screen keyboard
                        keyboardController?.hide()
                    }

                    is AddNewWeatherAlertScreen.Event.OnReminderNotesUpdated -> {
                        reminderNotes = event.notes
                    }

                    AddNewWeatherAlertScreen.Event.GoBack -> {
                        snackbarData = null
                        navigator.pop()
                    }

                    AddNewWeatherAlertScreen.Event.ForecastServiceIconClicked -> {
                        showServicePickerSheet = true
                    }

                    AddNewWeatherAlertScreen.Event.DismissServicePickerSheet -> {
                        showServicePickerSheet = false
                    }

                    is AddNewWeatherAlertScreen.Event.ForecastServiceSelected -> {
                        showServicePickerSheet = false
                        selectedApiService = event.service
                        scope.launch {
                            preferencesManager.savePreferredWeatherService(event.service)
                        }
                    }

                    AddNewWeatherAlertScreen.Event.OpenSettingsFromPicker -> {
                        showServicePickerSheet = false
                        navigator.goTo(UserSettingsScreen)
                    }
                }
            }
        }

        /**
         * Maps every save failure type to its user-facing message, so no failure branch can
         * forget the rollback performed by the caller.
         */
        private fun saveFailureSnackbar(
            failure: ApiResult.Failure<Unit>,
            apiService: WeatherForecastService?,
        ): SnackbarData =
            when (failure) {
                is ApiResult.Failure.ApiFailure -> {
                    SnackbarData(message = "Failed to save alert settings. Please try again later.") {}
                }

                is ApiResult.Failure.NetworkFailure -> {
                    SnackbarData(message = "Network error. Please check your internet connection.") {}
                }

                is ApiResult.Failure.UnknownFailure -> {
                    SnackbarData(message = "Failed to save alert settings. Please try again later.") {}
                }

                is ApiResult.Failure.HttpFailure -> {
                    saveHttpFailureSnackbar(failure.code, apiService)
                }
            }

        private fun saveHttpFailureSnackbar(
            code: Int,
            apiService: WeatherForecastService?,
        ): SnackbarData {
            val addKeySnackbar: (String) -> SnackbarData = { message ->
                if (apiService == null) {
                    SnackbarData(message = message) {}
                } else {
                    SnackbarData(message = message, actionLabel = "Add Key") {
                        navigator.goTo(
                            BringYourOwnApiKeyScreen(
                                weatherApiService = apiService,
                                isOriginatedFromError = true,
                            ),
                        )
                    }
                }
            }

            return when {
                isApiKeyRecoverableHttpFailure(apiService, code) -> {
                    val message =
                        if (code == OpenWeatherService.ERROR_HTTP_TOO_MANY_REQUESTS) {
                            "This public API key's rate limit has been exceeded. Please add your own API key."
                        } else {
                            "The weather API is likely exhausted or not active. Please add your own API key."
                        }
                    addKeySnackbar(message)
                }

                code == OpenWeatherService.ERROR_HTTP_NOT_FOUND -> {
                    SnackbarData(
                        message =
                            "The weather API is unable to find a forecast for the city you have selected. " +
                                "Please try a different nearby city.",
                    ) {}
                }

                else -> {
                    SnackbarData(message = "Failed to save alert settings. Please try again later.") {}
                }
            }
        }

        @CircuitInject(AddNewWeatherAlertScreen::class, AppScope::class)
        @AssistedFactory
        fun interface Factory {
            fun create(navigator: Navigator): AddWeatherAlertPresenter
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@CircuitInject(AddNewWeatherAlertScreen::class, AppScope::class)
@Composable
fun AddNewWeatherAlertScreen(
    state: AddNewWeatherAlertScreen.State,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Configure Alerts") },
                navigationIcon = {
                    IconButton(onClick = {
                        state.eventSink(AddNewWeatherAlertScreen.Event.GoBack)
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Go back",
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPaddingValues ->
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .padding(contentPaddingValues)
                    .consumeWindowInsets(contentPaddingValues)
                    .imePadding()
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            val checkedList: SnapshotStateList<Int> = remember { mutableStateListOf() }
            var selectedIndex: Int by remember { mutableIntStateOf(0) }
            val selectedAlertCategory: WeatherAlertCategory by remember {
                derivedStateOf { WeatherAlertCategory.entries[selectedIndex] }
            }

            AnimatedVisibility(visible = state.isApiCallInProgress) {
                // Show loading indicator when API call is in progress
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            state.selectedApiService?.let {
                CurrentApiServiceStateUi(it, state.eventSink)
            }

            if (state.showServicePickerSheet) {
                ForecastServicePickerBottomSheet(
                    selectedService = state.selectedApiService,
                    onServiceSelected = { service ->
                        state.eventSink(AddNewWeatherAlertScreen.Event.ForecastServiceSelected(service))
                    },
                    onOpenSettings = {
                        state.eventSink(AddNewWeatherAlertScreen.Event.OpenSettingsFromPicker)
                    },
                    onDismiss = {
                        state.eventSink(AddNewWeatherAlertScreen.Event.DismissServicePickerSheet)
                    },
                )
            }

            EditableCityInputDropdownMenu(
                onQueryChange = {
                    state.eventSink(AddNewWeatherAlertScreen.Event.SearchQueryChanged(it))
                },
                suggestions = state.citySuggestions,
                onSuggestionClick = {
                    state.eventSink(AddNewWeatherAlertScreen.Event.OnCitySelected(it))
                },
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                WeatherAlertCategory.entries.forEachIndexed { index, alertCategory ->
                    SegmentedButton(
                        shape =
                            SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = WeatherAlertCategory.entries.size,
                            ),
                        icon = {
                            SegmentedButtonDefaults.Icon(active = index in checkedList) {
                                Icon(
                                    painter = painterResource(id = alertCategory.iconRes()),
                                    contentDescription = "${alertCategory.label} alert type",
                                    modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                                )
                            }
                        },
                        onClick = { selectedIndex = index },
                        selected = index == selectedIndex,
                    ) { Text(alertCategory.label) }
                }
            }

            Crossfade(targetState = selectedIndex, label = "threshold-slider") { thresholdIndex ->
                when (thresholdIndex) {
                    0 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            // Snow Threshold Slider
                            Text(
                                text = "Snowfall Threshold: ${"%.1f".format(
                                    state.snowThreshold,
                                )} ${WeatherAlertCategory.SNOW_FALL.unit}",
                            )
                            Text(
                                text = formatThresholdEquivalents(state.snowThreshold),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // https://m3.material.io/components/sliders/overview
                            // https://developer.android.com/develop/ui/compose/components/slider?hl=en
                            Slider(
                                value = state.snowThreshold,
                                onValueChange = {
                                    state.eventSink(
                                        AddNewWeatherAlertScreen.Event.SnowThresholdChanged(
                                            value = it,
                                        ),
                                    )
                                },
                                valueRange = 10f..100f,
                            )
                        }
                    }

                    1 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            // Rain Threshold Slider
                            Text(
                                text = "Rainfall Threshold: ${"%.1f".format(
                                    state.rainThreshold,
                                )} ${WeatherAlertCategory.RAIN_FALL.unit}",
                            )
                            Text(
                                text = formatThresholdEquivalents(state.rainThreshold),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // https://m3.material.io/components/sliders/overview
                            // https://developer.android.com/develop/ui/compose/components/slider?hl=en
                            Slider(
                                value = state.rainThreshold,
                                onValueChange = {
                                    state.eventSink(
                                        AddNewWeatherAlertScreen.Event.RainThresholdChanged(
                                            value = it,
                                        ),
                                    )
                                },
                                valueRange = 1f..50f,
                            )
                        }
                    }
                }
            }

            NotificationPermissionStatusUi()

            ReminderNotesUi(
                notes = state.reminderNotes,
                onValueChange = {
                    state.eventSink(AddNewWeatherAlertScreen.Event.OnReminderNotesUpdated(notes = it))
                },
            )

            Button(
                enabled = state.isAllInputValid,
                onClick = {
                    state.eventSink(
                        AddNewWeatherAlertScreen.Event.SaveSettingsClicked(
                            selectedAlertType = selectedAlertCategory,
                            snowThreshold = state.snowThreshold,
                            rainThreshold = state.rainThreshold,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Add Alert Settings")
            }
        }
    }

    LaunchedEffect(state.snackbarData) {
        val data = state.snackbarData
        if (data != null) {
            val snackbarResult = snackbarHostState.showSnackbar(data.message, data.actionLabel)
            when (snackbarResult) {
                SnackbarResult.Dismissed -> {
                    Timber.d("Snackbar dismissed")
                }

                SnackbarResult.ActionPerformed -> {
                    data.action()
                }
            }
        } else {
            Timber.d("Snackbar data is null - hide")
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }
}

@Composable
private fun CurrentApiServiceStateUi(
    weatherForecastService: WeatherForecastService,
    eventSink: (AddNewWeatherAlertScreen.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    val serviceConfig = weatherForecastService.serviceConfig()
    val shape = RoundedCornerShape(12.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .clickable(role = Role.Button) {
                    eventSink(AddNewWeatherAlertScreen.Event.ForecastServiceIconClicked)
                },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Forecast data source",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Image(
                    painter = painterResource(id = serviceConfig.logoResId),
                    contentDescription = "${serviceConfig.serviceName} logo",
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier =
                        Modifier
                            .height(22.dp)
                            .widthIn(max = 140.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Change",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForecastServicePickerBottomSheet(
    selectedService: WeatherForecastService?,
    onServiceSelected: (WeatherForecastService) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val enabledServices = remember { WeatherForecastService.entries.filter { it.isEnabled } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MaterialTheme.dimensions.horizontalScreenPadding)
                    .padding(bottom = 28.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Forecast data source",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "Choose which weather provider is used for forecasts and alerts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                enabledServices.forEach { service ->
                    val config = service.serviceConfig()
                    val isSelected = service == selectedService
                    val itemShape = RoundedCornerShape(12.dp)
                    Surface(
                        shape = itemShape,
                        color =
                            if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        border =
                            if (isSelected) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(itemShape)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { onServiceSelected(service) },
                                ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier =
                                Modifier
                                    .defaultMinSize(minHeight = 56.dp)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                            Text(
                                text = config.serviceName,
                                style = MaterialTheme.typography.titleMedium,
                                color =
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                modifier = Modifier.weight(1f),
                            )
                            Image(
                                painter = painterResource(id = config.logoResId),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterEnd,
                                modifier =
                                    Modifier
                                        .height(22.dp)
                                        .widthIn(max = 120.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text("Manage API keys & settings")
            }
        }
    }
}

@Composable
fun ReminderNotesUi(
    notes: String,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = notes,
        onValueChange = onValueChange,
        label = { Text("Reminder Notes") },
        modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("📝 Supports some markdown: **bold**, _italic_, and * list-items.") },
        placeholder = {
            Text(
                text = "(Optional) Notes that will appear in the alert notification.",
                style = MaterialTheme.typography.labelSmall,
            )
        },
        singleLine = false,
        minLines = 3,
        maxLines = 5,
    )
}

/**
 * Displays the app-level notification permission state as a clear status card rather than a
 * per-alert toggle switch (issue #662).
 */
@Composable
fun NotificationPermissionStatusUi() {
    if (!requiresNotificationPermission()) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    var permissionDenied by remember { mutableStateOf(false) }
    var grantedDuringSession by remember { mutableStateOf(false) }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
        ) { isGranted ->
            permissionGranted = isGranted
            permissionDenied = !isGranted
            if (isGranted) {
                grantedDuringSession = true
            }
        }

    DisposableEffect(lifecycleOwner, context) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    val granted = hasNotificationPermission(context)
                    if (granted && !permissionGranted) {
                        grantedDuringSession = true
                        permissionDenied = false
                    }
                    permissionGranted = granted
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val showCard = !permissionGranted || grantedDuringSession
    AnimatedVisibility(
        visible = showCard,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        if (permissionGranted) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        tint = MaterialTheme.colorScheme.secondary,
                        contentDescription = null,
                    )
                    Text(
                        text = "Notifications enabled for alerts",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.warning_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text =
                                if (permissionDenied) {
                                    "Notification permission denied"
                                } else {
                                    "Notifications are turned off"
                                },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Allow app notifications so you can receive alerts when thresholds are met.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(
                        onClick = {
                            if (permissionDenied) {
                                val intent =
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                context.startActivity(intent)
                            } else {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    ) {
                        Text(
                            text = if (permissionDenied) "Settings" else "Enable",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Formats a millimetre threshold with human-friendly centimetre and inch equivalents (issue #663).
 */
internal fun formatThresholdEquivalents(millimeters: Float): String {
    val centimeters = millimeters / 10f
    val inches = millimeters / 25.4f
    return "≈ %.1f cm  •  %.1f in".format(centimeters, inches)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditableCityInputDropdownMenu(
    onQueryChange: (String) -> Unit,
    suggestions: List<City>,
    onSuggestionClick: (City) -> Unit,
) {
    val textFieldState: TextFieldState = rememberTextFieldState()
    var lastSelectedCity by remember { mutableStateOf<City?>(null) }

    // The text that the user inputs into the text field can be used to filter the options.
    // This sample uses string subsequence matching.
    val filteredOptions = suggestions

    val (allowExpanded, setExpanded) = remember { mutableStateOf(false) }
    val expanded = allowExpanded && filteredOptions.isNotEmpty()

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = setExpanded,
    ) {
        OutlinedTextField(
            value = textFieldState.text.toString(),
            onValueChange = { newValue ->
                lastSelectedCity = null
                textFieldState.setTextAndPlaceCursorAtEnd(newValue)
                onQueryChange(newValue)
                setExpanded(newValue.isNotEmpty())
            },
            // The `menuAnchor` modifier must be passed to the text field to handle
            // expanding/collapsing the menu on click. An editable text field has
            // the anchor type `PrimaryEditable`.
            modifier =
                Modifier
                    .fillMaxWidth()
                    .menuAnchor(PrimaryEditable),
            label = { Text("City") },
            placeholder = { Text("Search and select city...") },
            singleLine = true,
            // Commented because of grey tint color in the box
            // colors = ExposedDropdownMenuDefaults.textFieldColors(),
            leadingIcon = {
                Icon(
                    painter = painterResource(id = R.drawable.location_city_24dp),
                    contentDescription = "City search",
                )
            },
            trailingIcon = {
                lastSelectedCity?.let {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "City selected",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier =
                            Modifier.clickable {
                                textFieldState.setTextAndPlaceCursorAtEnd("")
                                onQueryChange("")
                                setExpanded(false)
                                lastSelectedCity = null
                            },
                    )
                }
            },
        )
        ExposedDropdownMenu(
            modifier = Modifier.heightIn(max = 280.dp),
            expanded = expanded,
            onDismissRequest = { setExpanded(false) },
        ) {
            filteredOptions.forEach { city ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(text = city.cityName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                            Text(text = "${city.city}, ${city.provStateName}, ${city.country}", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    onClick = {
                        textFieldState.setTextAndPlaceCursorAtEnd(city.cityName)
                        setExpanded(false)
                        lastSelectedCity = city
                        onSuggestionClick(city)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/**
 * Whether an HTTP failure means the user can recover by supplying their own API key.
 *
 * Each provider signals an exhausted/invalid key differently, so the mapping is provider-aware.
 */
internal fun isApiKeyRecoverableHttpFailure(
    service: WeatherForecastService?,
    code: Int,
): Boolean =
    when (service) {
        WeatherForecastService.OPEN_WEATHER_MAP -> {
            code == OpenWeatherService.ERROR_HTTP_UNAUTHORIZED ||
                code == OpenWeatherService.ERROR_HTTP_TOO_MANY_REQUESTS
        }

        WeatherForecastService.TOMORROW_IO -> {
            code == TomorrowIoService.ERROR_HTTP_FORBIDDEN
        }

        WeatherForecastService.WEATHER_API -> {
            code == WeatherApiService.ERROR_HTTP_UNAUTHORIZED ||
                code == WeatherApiService.ERROR_HTTP_FORBIDDEN
        }

        WeatherForecastService.VISUAL_CROSSING -> {
            code == VisualCrossingService.ERROR_HTTP_UNAUTHORIZED ||
                code == VisualCrossingService.ERROR_HTTP_TOO_MANY_REQUESTS
        }

        WeatherForecastService.OPEN_METEO, null -> {
            false
        }
    }

private fun requiresNotificationPermission() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

private fun hasNotificationPermission(context: Context) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

@Preview(showBackground = true, name = "Light Mode")
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, name = "Dark Mode")
@Composable
private fun AddWeatherAlertScreenPreview() {
    WeatherAlertAppTheme {
        AddNewWeatherAlertScreen(
            AddNewWeatherAlertScreen.State(
                selectedApiService = WeatherForecastService.OPEN_WEATHER_MAP,
                citySuggestions = emptyList(),
                snowThreshold = 5.0f,
                rainThreshold = 10.0f,
                isAllInputValid = true,
                isApiCallInProgress = true,
                reminderNotes = "Remember to bring boots and a shovel.",
            ) {},
        )
    }
}
