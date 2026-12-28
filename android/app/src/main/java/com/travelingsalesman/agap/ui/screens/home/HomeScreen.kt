package com.travelingsalesman.agap.ui.screens.home

import androidx.compose.foundation.lazy.rememberLazyListState
import com.travelingsalesman.agap.ui.components.BottomBarRise
import android.content.Intent
import android.Manifest
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.MainActivity
import com.travelingsalesman.agap.ui.components.AgapTopBar
import com.travelingsalesman.agap.ui.components.EmergencySosJoystick
import com.travelingsalesman.agap.ui.components.KeepUprightOnPhones
import com.travelingsalesman.agap.ui.theme.AgapSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToProfile: () -> Unit,
    onNavigateToReport: () -> Unit = {},
    onNavigateToCheckIn: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    scrollToTop: Boolean = false,
    onScrolledToTop: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val checkInTimer by viewModel.checkInTimer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showRelayDetails by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToTop) {
        if (scrollToTop) try { listState.animateScrollToItem(0) } finally { onScrolledToTop() }
    }

    var hasLocationPermission by remember {
        mutableStateOf(hasAnyLocationPermission(context))
    }
    var gpsEnabled by remember {
        mutableStateOf(isGpsProviderEnabled(context))
    }
    var showLocationRequirementDialog by remember {
        mutableStateOf(false)
    }
    var locationPermissionRequestedOnce by remember {
        mutableStateOf(false)
    }
    var entryLocationCheckDone by remember {
        mutableStateOf(false)
    }

    val locationReady = hasLocationPermission && gpsEnabled

    val systemSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasLocationPermission = hasAnyLocationPermission(context)
        gpsEnabled = isGpsProviderEnabled(context)

        if (!hasLocationPermission || !gpsEnabled) {
            showLocationRequirementDialog = true
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        locationPermissionRequestedOnce = true
        hasLocationPermission = hasAnyLocationPermission(context)
        gpsEnabled = isGpsProviderEnabled(context)

        if (hasLocationPermission && !gpsEnabled) {
            showLocationRequirementDialog = true
        } else if (!hasLocationPermission) {
            showLocationRequirementDialog = true
        }
    }

    fun refreshLocationReadiness(): Boolean {
        hasLocationPermission = hasAnyLocationPermission(context)
        gpsEnabled = isGpsProviderEnabled(context)
        return hasLocationPermission && gpsEnabled
    }

    fun requestLocationReadiness() {
        refreshLocationReadiness()
        showLocationRequirementDialog = true
    }

    LaunchedEffect(Unit) {
        val activity = context as? MainActivity
        if (activity != null && !activity.hasCorePermissions()) {
            activity.checkAndRequestPermissions()
        }
        if (!entryLocationCheckDone) {
            entryLocationCheckDone = true
            if (!refreshLocationReadiness()) {
                showLocationRequirementDialog = true
            }
        }
    }

    // Location may have been switched on or off outside the app.
    LifecycleResumeEffect(Unit) {
        refreshLocationReadiness()
        onPauseOrDispose { }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) viewModel.onLocationPermissionGranted()
    }

    if (showLocationRequirementDialog) {
        LocationRequirementDialog(
            hasLocationPermission = hasLocationPermission,
            gpsEnabled = gpsEnabled,
            permissionWasRequested = locationPermissionRequestedOnce,
            onDismiss = {
                showLocationRequirementDialog = false
            },
            onConfirm = {
                when {
                    !hasLocationPermission && !locationPermissionRequestedOnce -> {
                        showLocationRequirementDialog = false
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }

                    !hasLocationPermission -> {
                        showLocationRequirementDialog = false
                        systemSettingsLauncher.launch(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }

                    !gpsEnabled -> {
                        showLocationRequirementDialog = false
                        systemSettingsLauncher.launch(
                            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        )
                    }

                    else -> {
                        showLocationRequirementDialog = false
                    }
                }
            }
        )
    }

    KeepUprightOnPhones()

    Scaffold(
        modifier = modifier,
        topBar = {
            AgapTopBar(
                title = "Emergency assistance",
                onProfileClick = onNavigateToProfile,
                notificationCount = uiState.unreadNotificationCount,
                pendingPacketCount = uiState.pendingPacketCount,
                bleMeshState = uiState.bleMeshState,
                onNotificationClick = onNavigateToNotifications
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Down to the last type, the dial needs about 400 dp, and the words above it 110 dp at normal text
                // size. On a lower screen both get smaller, so nobody has to scroll to find the right type.
                val isLow = maxHeight < 400.dp + 110.dp * LocalDensity.current.fontScale
                val side = maxOf(AgapSpacing.xl, (maxWidth - 560.dp) / 2)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = side,
                        end = side,
                        top = if (isLow) AgapSpacing.sm else AgapSpacing.md,
                        bottom = AgapSpacing.xxl + BottomBarRise
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (isLow) AgapSpacing.md else AgapSpacing.lg)
                ) {
                    item {
                        HomeReadiness(
                            isOnline = uiState.isOnline,
                            hasLocationPermission = hasLocationPermission,
                            gpsEnabled = gpsEnabled,
                            hasLocationFix = uiState.userLocation != null,
                            meshPeers = uiState.bleMeshState.nearbyDeviceCount
                        )
                    }

                    if (!locationReady) {
                        item {
                            SosLocationGuardBanner(
                                hasLocationPermission = hasLocationPermission,
                                onFixLocation = ::requestLocationReadiness
                            )
                        }
                    }

                    // The key keeps the type picked from the list when the banner above comes or goes.
                    item(key = "sos-dial") {
                        // Works without a location: an SOS with no position is better than none.
                        EmergencySosJoystick(
                            emergencyTypes = uiState.emergencyTypes,
                            selectedTypeCode = uiState.selectedEmergencyTypeCode,
                            onTypeSelected = viewModel::selectEmergencyType,
                            onEmergencyTriggered = viewModel::startSosCountdown,
                            isLoading = uiState.isSendingSos || uiState.isSosPending,
                            hapticsEnabled = uiState.vibrationAlertsEnabled,
                            compact = isLow
                        )
                    }

                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)
                        ) {
                            DetailedReportAction(
                                onClick = onNavigateToReport,
                                isOnline = uiState.isOnline,
                                transmissionMode = uiState.transmissionMode,
                                modifier = Modifier.fillMaxWidth()
                            )
                            CheckInAction(timer = checkInTimer, onClick = onNavigateToCheckIn)
                            CommunicationsCard(
                                uiState = uiState,
                                expanded = showRelayDetails,
                                onExpandedChange = { showRelayDetails = !showRelayDetails },
                                onTransmissionModeSelected = viewModel::selectTransmissionMode,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
