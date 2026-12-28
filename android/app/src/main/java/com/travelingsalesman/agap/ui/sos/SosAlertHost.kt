package com.travelingsalesman.agap.ui.sos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.travelingsalesman.agap.core.sos.SosCoordinator
import com.travelingsalesman.agap.data.local.EmergencyPreferencesManager
import com.travelingsalesman.agap.data.repository.EmergencyTypeRepository
import com.travelingsalesman.agap.ui.components.EmergencyTypeList
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.LargeTextSosLabels
import com.travelingsalesman.agap.ui.components.MoreTypesTarget
import com.travelingsalesman.agap.ui.components.PremiumEmergencyTarget
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.components.nearestRadialIndex
import com.travelingsalesman.agap.ui.components.offeredOrFirst
import com.travelingsalesman.agap.ui.components.rememberSosDial
import com.travelingsalesman.agap.ui.components.toEmergencyTypeOptions
import com.travelingsalesman.agap.ui.theme.AgapShape
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class SosAlertViewModel @Inject constructor(
    val coordinator: SosCoordinator,
    emergencyTypeRepository: EmergencyTypeRepository,
    preferencesManager: EmergencyPreferencesManager
) : ViewModel() {
    val emergencyTypes = emergencyTypeRepository.getActiveEmergencyTypesFlow()
        .map { it.toEmergencyTypeOptions() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, defaultEmergencyTypeOptions())

    val hapticsEnabled = preferencesManager.preferences
        .map { it.vibrationAlert }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)
}

/** Shows the pending SOS above whichever screen is open. */
@Composable
fun SosAlertHost(modifier: Modifier = Modifier, viewModel: SosAlertViewModel = hiltViewModel()) {
    val coordinator = viewModel.coordinator
    val state by coordinator.state.collectAsStateWithLifecycle()
    val types by viewModel.emergencyTypes.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it, withDismissAction = true, duration = androidx.compose.material3.SnackbarDuration.Long)
            coordinator.clearMessage()
        }
    }

    state.countdown?.let {
        SosCountdownOverlay(it, hapticsEnabled, onCancel = coordinator::cancel, onSendNow = coordinator::sendNow)
    }
    state.pickerSecondsRemaining?.let { seconds ->
        SosTypePicker(
            emergencyTypes = types,
            secondsRemaining = seconds,
            onChosen = {
                // The picker keeps its types during a swipe and in the list, so this one may just have been removed.
                val type = types.offeredOrFirst(it.code)
                coordinator.startCountdown(type.code, type.displayName)
            },
            onKeepOpen = coordinator::keepPickerOpen,
            onCancel = coordinator::cancel
        )
    }

    Box(modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
        // Clears the navigation bar at the bottom of most screens.
        SnackbarHost(snackbar, Modifier.padding(bottom = 88.dp))
    }
}

/**
 * Swipe toward a type from anywhere, or tap it. Uses the same directions as the joystick. With more
 * types than the dial has places, More opens a list of all of them. Large text always has the list.
 */
@Composable
internal fun SosTypePicker(
    emergencyTypes: List<EmergencyTypeOption>,
    secondsRemaining: Int,
    onChosen: (EmergencyTypeOption) -> Unit,
    onCancel: () -> Unit,
    onKeepOpen: () -> Unit = {}
) {
    val choose by rememberUpdatedState(onChosen)
    val keepOpen by rememberUpdatedState(onKeepOpen)
    var swipe by remember { mutableStateOf(Offset.Zero) }
    var showList by rememberSaveable { mutableStateOf(false) }
    val openList = {
        swipe = Offset.Zero
        showList = true
        keepOpen()
    }
    // A second tap on More must not choose the type that the list then has under the finger.
    var isListReady by remember { mutableStateOf(false) }
    LaunchedEffect(showList) {
        if (showList) delay(LIST_GUARD_MS)
        isListReady = showList
    }
    // Scrolling through many types takes time, and shows that someone is still choosing.
    val listScroll = rememberScrollState()
    LaunchedEffect(listScroll.isScrollInProgress) {
        if (listScroll.isScrollInProgress) keepOpen()
    }
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { SWIPE_THRESHOLD.toPx() }
    val largeText = density.fontScale > 1.3f
    val dialState = rememberSosDial(emergencyTypes, isFrozen = showList || swipe != Offset.Zero)
    val dial = dialState.value
    val candidate = if (swipe.getDistance() >= swipeThresholdPx) nearestRadialIndex(swipe, dial.targetCount) else -1

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(enabled = showList && !largeText) { showList = false }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    // The list is tapped and may need to scroll instead.
                    .then(
                        if (largeText || showList) {
                            Modifier.verticalScroll(listScroll)
                        } else {
                            Modifier.pointerInput(swipeThresholdPx) {
                                detectDragGestures(
                                    onDragStart = { swipe = Offset.Zero },
                                    onDragCancel = { swipe = Offset.Zero },
                                    onDragEnd = {
                                        val end = swipe
                                        swipe = Offset.Zero
                                        if (end.getDistance() >= swipeThresholdPx) {
                                            val shown = dialState.value
                                            val index = nearestRadialIndex(end, shown.targetCount)
                                            if (shown.isMore(index)) openList() else choose(shown.types[index])
                                        }
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        swipe += amount
                                    }
                                )
                            }
                        }
                    )
                    .padding(AgapSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "What is the emergency?",
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        if (largeText || showList) "Tap one. You can still cancel." else "Swipe toward one, or tap it. You can still cancel.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = AgapSpacing.sm)
                    )
                }

                if (largeText) {
                    LargeTextSosLabels(dial.ordered, selectedCode = "", enabled = true) { code ->
                        dial.ordered.firstOrNull { it.code == code }?.let(onChosen)
                    }
                } else if (showList) {
                    EmergencyTypeList(
                        dial.listed,
                        selectedCode = "",
                        onChosen = { if (isListReady) onChosen(it) },
                        modifier = Modifier.widthIn(max = 480.dp).padding(vertical = AgapSpacing.lg)
                    )
                } else {
                    BoxWithConstraints(
                        Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        val radius = (maxWidth - TARGET_SIZE) / 2
                        repeat(dial.targetCount) { index ->
                            val angle = -PI / 2 + index * 2 * PI / dial.targetCount
                            val place = Modifier
                                .offset(radius * cos(angle).toFloat(), radius * sin(angle).toFloat())
                                .size(TARGET_SIZE)
                            if (dial.isMore(index)) {
                                MoreTypesTarget(isCandidate = index == candidate, enabled = true, onClick = openList, modifier = place)
                            } else {
                                PremiumEmergencyTarget(
                                    option = dial.types[index],
                                    isCandidate = index == candidate,
                                    isSelected = false,
                                    enabled = true,
                                    onClick = { onChosen(dial.types[index]) },
                                    modifier = place
                                )
                            }
                        }
                    }
                }

                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Nothing is sent unless you choose. Closes in $secondsRemaining s.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = AgapSpacing.md)
                    )
                    OutlinedButton(
                        onClick = onCancel,
                        shape = AgapShape.pill,
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 56.dp)
                    ) {
                        Text("Cancel", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

private val TARGET_SIZE = 96.dp
private val SWIPE_THRESHOLD = 72.dp
private const val LIST_GUARD_MS = 500L
