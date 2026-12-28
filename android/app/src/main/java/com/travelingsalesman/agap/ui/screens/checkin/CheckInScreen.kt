package com.travelingsalesman.agap.ui.screens.checkin

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.core.checkin.CheckInStatus
import com.travelingsalesman.agap.core.checkin.CheckInTimer
import com.travelingsalesman.agap.ui.components.AgapTopBar
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.offeredOrFirst
import com.travelingsalesman.agap.ui.theme.AgapButtonColors
import com.travelingsalesman.agap.ui.theme.agapFieldColors
import com.travelingsalesman.agap.ui.theme.AgapShape
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import com.travelingsalesman.agap.ui.theme.AgapStatus
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.delay

internal const val SIGN_OUT_WARNING =
    "Check in first if you are safe. If you log out and miss the check-in, this phone cannot send your SOS until you sign in again."

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS

@Composable
fun CheckInScreen(onNavigateBack: () -> Unit, viewModel: CheckInViewModel = hiltViewModel()) {
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    val emergencyTypes by viewModel.emergencyTypes.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refreshAccess()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshAccess() }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = { AgapTopBar(title = "Check-in timer", showBackButton = true, onBackClick = onNavigateBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        CheckInContent(
            timer = timer,
            emergencyTypes = emergencyTypes,
            uiState = uiState,
            onArm = viewModel::arm,
            onCheckIn = viewModel::checkIn,
            onExtend = viewModel::extend,
            onDismissRaised = viewModel::dismissRaised,
            onAllowExactAlarms = { openExactAlarmSettings(context) },
            onAllowNotifications = { openNotificationSettings(context) },
            modifier = Modifier.padding(padding)
        )
    }
}

@Composable
internal fun CheckInContent(
    timer: CheckInTimer?,
    emergencyTypes: List<EmergencyTypeOption>,
    uiState: CheckInUiState,
    onArm: (dueAtMs: Long, emergencyType: String, note: String) -> Unit,
    onCheckIn: () -> Unit,
    onExtend: (Long) -> Unit,
    onDismissRaised: () -> Unit,
    onAllowExactAlarms: () -> Unit,
    onAllowNotifications: () -> Unit,
    modifier: Modifier = Modifier
) {
    val notices: @Composable () -> Unit = {
        if (!uiState.canNotify) {
            Notice("Notifications are off, so AGAP cannot remind you to check in.", "Turn on", onAllowNotifications)
        }
        if (!uiState.canBeExact) {
            Notice(
                "Android may send reminders and the SOS about 10 minutes late, or more if the phone is saving battery. " +
                    "Allow alarms for AGAP to keep them on time.",
                "Allow alarms", onAllowExactAlarms
            )
        }
    }
    if (timer == null) {
        CheckInSetup(emergencyTypes, uiState.isBusy, onArm, notices, modifier)
        return
    }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AgapSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AgapSpacing.lg)
    ) {
        when (timer.status) {
            CheckInStatus.ARMED -> RunningTimer(timer, uiState.isBusy, onCheckIn, onExtend)
            CheckInStatus.RAISING -> StatusText("Sending your SOS", "You did not check in, so AGAP is sending your SOS now.")
            CheckInStatus.RAISED -> {
                StatusText(
                    "Your SOS was sent or saved",
                    "You did not check in. The SOS stays open until responders close it. Home shows its progress."
                )
                Button(onClick = onDismissRaised, modifier = Modifier.fillMaxWidth()) { Text("Set a new timer") }
            }
            CheckInStatus.CHECKED_IN -> StatusText(
                "Checked in on this phone",
                "The server does not know yet. Connect to the internet before ${clockTime(timer.raiseAtMs)}, " +
                    "or it may still send an SOS."
            )
        }
        if (timer.status == CheckInStatus.ARMED) notices()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckInSetup(
    emergencyTypes: List<EmergencyTypeOption>,
    isBusy: Boolean,
    onArm: (Long, String, String) -> Unit,
    notices: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var dueAtMs by rememberSaveable { mutableLongStateOf(0L) }
    var chosenMinutes by rememberSaveable { mutableStateOf<Int?>(null) }
    var typeCode by rememberSaveable { mutableStateOf("MEDICAL") }
    val chosenType = emergencyTypes.offeredOrFirst(typeCode)
    var note by rememberSaveable { mutableStateOf("") }

    // The button stays on screen, so a small phone never hides it below the form.
    Column(modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(AgapSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AgapSpacing.lg)
        ) {
            StatusText(
                "When will you be safe?",
                "Check in by then. If you do not, AGAP waits 5 more minutes and sends an SOS with your last known position."
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)) {
                listOf(30 to "30 min", 60 to "1 hour", 120 to "2 hours", 240 to "4 hours").forEach { (minutes, label) ->
                    FilterChip(
                        selected = chosenMinutes == minutes,
                        onClick = {
                            chosenMinutes = minutes
                            dueAtMs = System.currentTimeMillis() + minutes * MINUTE_MS
                        },
                        label = { Text(label) }
                    )
                }
                FilterChip(
                    selected = dueAtMs > 0L && chosenMinutes == null,
                    onClick = {
                        pickTime(context) {
                            chosenMinutes = null
                            dueAtMs = it
                        }
                    },
                    label = { Text("Pick a time") }
                )
            }
            if (dueAtMs > 0L) {
                Text("Check in by ${dayAndTime(dueAtMs)}", style = MaterialTheme.typography.titleLarge)
            }

            Text("Ask for", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)) {
                emergencyTypes.forEach { type ->
                    FilterChip(
                        selected = type == chosenType,
                        onClick = { typeCode = type.code },
                        label = { Text(type.displayName) }
                    )
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(CheckInTimer.MAX_NOTE_LENGTH) },
                label = { Text("Note for responders (optional)") },
                placeholder = { Text("Walking home from work") },
                modifier = Modifier.fillMaxWidth(),
                colors = agapFieldColors()
            )
            Text(
                "Without internet, only this phone runs the timer. If it is off or broken, nothing is sent.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            notices()
        }
        Button(
            onClick = {
                // Counted from this tap, not from when the choice was made.
                val due = chosenMinutes?.let { System.currentTimeMillis() + it * MINUTE_MS } ?: dueAtMs
                onArm(due, chosenType.code, note)
            },
            enabled = dueAtMs > 0L && !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AgapSpacing.lg, vertical = AgapSpacing.md)
                .heightIn(min = 56.dp)
        ) { Text(if (dueAtMs > 0L) "Start timer" else "Choose a time first") }
    }
}

@Composable
private fun RunningTimer(
    timer: CheckInTimer,
    isBusy: Boolean,
    onCheckIn: () -> Unit,
    onExtend: (Long) -> Unit
) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1_000L)
            value = System.currentTimeMillis()
        }
    }
    val isDue = now >= timer.dueAtMs
    val target = if (isDue) timer.raiseAtMs else timer.dueAtMs
    val remaining = DateUtils.formatElapsedTime(((target - now) / 1_000L).coerceAtLeast(0L))

    StatusText(
        if (isDue) "Are you safe? Check in now" else "Check in by ${dayAndTime(timer.dueAtMs)}",
        if (isDue) "AGAP sends an SOS in $remaining." else "$remaining left. An SOS goes out at ${clockTime(timer.raiseAtMs)} if you do not check in."
    )
    Button(
        onClick = onCheckIn,
        enabled = !isBusy,
        // Green: red means danger everywhere else in the app.
        colors = ButtonDefaults.buttonColors(
            containerColor = AgapStatus.success,
            contentColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
    ) { Text("I'm safe", style = MaterialTheme.typography.titleLarge) }
    OutlinedButton(onClick = { onExtend(30 * MINUTE_MS) }, enabled = !isBusy, modifier = Modifier.fillMaxWidth(), colors = AgapButtonColors.outlined) {
        Text("Add 30 minutes")
    }
    OutlinedButton(onClick = { onExtend(HOUR_MS) }, enabled = !isBusy, modifier = Modifier.fillMaxWidth(), colors = AgapButtonColors.outlined) {
        Text("Add 1 hour")
    }

    if (timer.isServerProtected) {
        Text(
            "The server also has this timer. It sends the SOS even if this phone is off.",
            style = MaterialTheme.typography.bodyMedium
        )
    } else {
        Notice(
            "Only this phone is running the timer. If it is off or broken, nothing is sent." +
                // An earlier time may still be on the server after adding time without a connection.
                (timer.serverDueAtMs?.takeIf { it != timer.dueAtMs && timer.serverRunning }?.let {
                    " The server still has the earlier time, ${clockTime(it)}. Connect to the internet to update it."
                } ?: "")
        )
    }
    Text(
        timer.locationAtMs?.let { "Last position saved at ${clockTime(it)}." }
            ?: "No position saved yet. Turn on location so responders can find you.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (timer.note.isNotBlank()) {
        Text("Note: ${timer.note}", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StatusText(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() }
        )
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = AgapShape.lg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AgapSpacing.lg)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (action != null) {
                TextButton(
                    onClick = onAction,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
                ) { Text(action, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun clockTime(timeMs: Long): String = DateFormat.getTimeFormat(LocalContext.current).format(Date(timeMs))

@Composable
private fun dayAndTime(timeMs: Long): String =
    clockTime(timeMs) + if (DateUtils.isToday(timeMs)) "" else " tomorrow"

/** A time that has already passed today means tomorrow. */
private fun pickTime(context: Context, onPicked: (Long) -> Unit) {
    val now = Calendar.getInstance()
    TimePickerDialog(
        context,
        { _, hour, minute ->
            val picked = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            onPicked(picked.timeInMillis)
        },
        (now.get(Calendar.HOUR_OF_DAY) + 1) % 24, now.get(Calendar.MINUTE), DateFormat.is24HourFormat(context)
    ).show()
}

internal fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    openSettings(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
}

internal fun openNotificationSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        openAppSettings(context)
        return
    }
    openSettings(
        context,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
}

internal fun openSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        openAppSettings(context)
    }
}

internal fun openAppSettings(context: Context) = context.startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
)
