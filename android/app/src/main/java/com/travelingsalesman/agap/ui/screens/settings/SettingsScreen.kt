package com.travelingsalesman.agap.ui.screens.settings

import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.os.SystemClock
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.ui.components.AgapTopBar
import com.travelingsalesman.agap.ui.screens.checkin.openAppSettings
import com.travelingsalesman.agap.ui.screens.checkin.openExactAlarmSettings
import com.travelingsalesman.agap.ui.screens.checkin.openNotificationSettings
import com.travelingsalesman.agap.ui.screens.checkin.openSettings
import com.travelingsalesman.agap.ui.screens.profile.NavigationRow
import com.travelingsalesman.agap.ui.screens.profile.PreferenceToggleRow
import com.travelingsalesman.agap.ui.screens.profile.SettingsSection
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import kotlinx.coroutines.launch

internal enum class InfoPage(val title: String) {
    ABOUT("About AGAP"),
    TERMS("Terms of service"),
    PRIVACY("Privacy policy")
}

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var infoPage by rememberSaveable { mutableStateOf<InfoPage?>(null) }
    var access by remember { mutableStateOf(readPhoneAccess(context)) }

    var askedAtMs by rememberSaveable { mutableStateOf(0L) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        access = readPhoneAccess(context)
        // After repeated refusals Android answers at once without showing its prompt.
        val promptShown = SystemClock.elapsedRealtime() - askedAtMs > PROMPT_MIN_MS
        if (grants.values.none { it } && !promptShown) openAppSettings(context)
    }
    fun allow(allowed: Boolean, permissions: Array<String>) {
        if (allowed) return openAppSettings(context)
        askedAtMs = SystemClock.elapsedRealtime()
        permissionLauncher.launch(permissions)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = readPhoneAccess(context) }
    BackHandler(enabled = infoPage != null) { infoPage = null }

    Scaffold(
        topBar = {
            AgapTopBar(
                title = infoPage?.title ?: "Settings",
                showBackButton = true,
                onBackClick = { if (infoPage != null) infoPage = null else onNavigateBack() }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        val page = infoPage
        val settings = uiState
        when {
            page != null -> AboutLegalPage(page, Modifier.padding(padding))
            settings != null -> SettingsContent(
                settings = settings,
                access = access,
                onTransmissionMode = viewModel::setTransmissionMode,
                onVibration = viewModel::setVibration,
                onDarkTheme = viewModel::setDarkTheme,
                onOpenAccess = { item ->
                    when (item) {
                        AccessItem.LOCATION -> allow(access.location, locationPermissions)
                        AccessItem.NEARBY -> allow(access.nearbyDevices, nearbyPermissions())
                        AccessItem.NOTIFICATIONS -> openNotificationSettings(context)
                        AccessItem.ALARMS -> openExactAlarmSettings(context)
                        AccessItem.BACKGROUND -> openSettings(context, backgroundAccessIntent(context, access.background))
                    }
                },
                onAddTile = {
                    fun show(message: String) { scope.launch { snackbarHostState.showSnackbar(message) } }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        requestSosTile(context, ::show)
                    } else {
                        show("Swipe down twice, tap the pencil, then drag AGAP SOS into your buttons.")
                    }
                },
                onOpenInfo = { infoPage = it },
                modifier = Modifier.padding(padding)
            )
        }
    }
}

private const val PROMPT_MIN_MS = 500L

internal enum class AccessItem { LOCATION, NEARBY, NOTIFICATIONS, ALARMS, BACKGROUND }

@Composable
internal fun SettingsContent(
    settings: SettingsUiState,
    access: PhoneAccess,
    onTransmissionMode: (TransmissionMode) -> Unit,
    onVibration: (Boolean) -> Unit,
    onDarkTheme: (Boolean) -> Unit,
    onOpenAccess: (AccessItem) -> Unit,
    onAddTile: () -> Unit,
    onOpenInfo: (InfoPage) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AgapSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AgapSpacing.xl)
    ) {
        SettingsSection(title = "How alerts are sent") {
            Column(Modifier.selectableGroup()) {
                ModeRow(
                    "Automatic", "Uses the internet, or nearby phones when there is none. Best for most people.",
                    settings.transmissionMode == TransmissionMode.AUTO
                ) { onTransmissionMode(TransmissionMode.AUTO) }
                ModeRow(
                    "Internet only", "Your alerts wait on this phone until it is online.",
                    settings.transmissionMode == TransmissionMode.FORCE_INTERNET
                ) { onTransmissionMode(TransmissionMode.FORCE_INTERNET) }
                ModeRow(
                    "Nearby phones only", "Nothing uses the internet, even when it works. Another AGAP phone must be close.",
                    settings.transmissionMode == TransmissionMode.FORCE_BLE_MESH
                ) { onTransmissionMode(TransmissionMode.FORCE_BLE_MESH) }
            }
        }

        SettingsSection(title = "Phone access") {
            AccessRow(AccessItem.LOCATION, "Location", "Shows responders where you are", access.location, onOpenAccess)
            AccessRow(AccessItem.NEARBY, "Nearby devices", "Sends alerts through other phones", access.nearbyDevices, onOpenAccess)
            AccessRow(AccessItem.NOTIFICATIONS, "Notifications", "Replies and check-in reminders", access.notifications, onOpenAccess)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AccessRow(AccessItem.ALARMS, "Alarms", "Keeps the check-in timer on time", access.exactAlarms, onOpenAccess)
            }
            AccessRow(AccessItem.BACKGROUND, "Run in the background", "Keeps relaying while the screen is off", access.background, onOpenAccess)
        }

        SettingsSection(title = "Quick access") {
            NavigationRow(
                icon = Icons.Outlined.WarningAmber,
                title = "Add the SOS button to quick settings",
                subtitle = "Swipe down from the top of the screen to reach it",
                onClick = onAddTile
            )
        }

        SettingsSection(title = "Display and vibration") {
            PreferenceToggleRow(
                icon = Icons.Outlined.DarkMode,
                title = "Dark theme",
                subtitle = "Easier on the eyes at night",
                checked = settings.darkTheme,
                onCheckedChange = onDarkTheme
            )
            PreferenceToggleRow(
                icon = Icons.Outlined.Vibration,
                title = "SOS vibration",
                subtitle = "Vibrates while you send an SOS and during its countdown",
                checked = settings.vibration,
                onCheckedChange = onVibration
            )
        }

        SettingsSection(title = "About") {
            NavigationRow(Icons.Outlined.Info, "About AGAP", onClick = { onOpenInfo(InfoPage.ABOUT) })
            NavigationRow(Icons.Outlined.Gavel, "Terms of service", onClick = { onOpenInfo(InfoPage.TERMS) })
            NavigationRow(Icons.Outlined.PrivacyTip, "Privacy policy", onClick = { onOpenInfo(InfoPage.PRIVACY) })
        }
    }
}

@Composable
private fun AccessRow(
    item: AccessItem,
    title: String,
    purpose: String,
    allowed: Boolean,
    onOpen: (AccessItem) -> Unit
) {
    NavigationRow(
        icon = when (item) {
            AccessItem.LOCATION -> Icons.Outlined.LocationOn
            AccessItem.NEARBY -> Icons.Outlined.Bluetooth
            AccessItem.NOTIFICATIONS -> Icons.Outlined.Notifications
            AccessItem.ALARMS -> Icons.Outlined.Alarm
            AccessItem.BACKGROUND -> Icons.Outlined.BatteryChargingFull
        },
        title = title,
        subtitle = if (allowed) "Allowed. $purpose." else "Off. Tap to allow. $purpose.",
        iconColor = if (allowed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        onClick = { onOpen(item) }
    )
}

@Composable
private fun ModeRow(title: String, description: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.md)
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
