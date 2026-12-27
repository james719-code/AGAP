package com.travelingsalesman.agap.ui.screens.home

import android.location.Location
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.travelingsalesman.agap.core.sos.CitizenSosTracker
import com.travelingsalesman.agap.core.checkin.CheckInManager
import com.travelingsalesman.agap.core.checkin.CheckInTimer
import com.travelingsalesman.agap.core.sos.SosCoordinator
import com.travelingsalesman.agap.core.bluetooth.BleMeshManager
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.bluetooth.BleMeshState
import com.travelingsalesman.agap.core.bluetooth.BleRelayScheduler
import com.travelingsalesman.agap.core.network.NetworkMonitor
import com.travelingsalesman.agap.core.network.WifiHotspotMonitor
import com.travelingsalesman.agap.core.util.whileObserved
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.EmergencyPreferencesManager
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.ResponderUnitEntity
import com.travelingsalesman.agap.data.repository.AuthRepository
import com.travelingsalesman.agap.data.repository.EmergencyTypeRepository
import com.travelingsalesman.agap.data.repository.IncidentRepository
import com.travelingsalesman.agap.data.repository.NotificationRepository
import com.travelingsalesman.agap.data.repository.ResponderRepository
import com.travelingsalesman.agap.data.repository.TelemetryRepository
import com.travelingsalesman.agap.location.LocationRepository
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.components.toEmergencyTypeOptions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isOnline: Boolean = true,
    val selectedEmergencyTypeCode: String = "MEDICAL",
    val emergencyTypes: List<EmergencyTypeOption> = defaultEmergencyTypeOptions(),
    val transmissionMode: TransmissionMode = TransmissionMode.AUTO,
    val pendingPacketCount: Int = 0,
    val userLocation: Location? = null,
    val incidents: List<IncidentEntity> = emptyList(),
    val responders: List<ResponderUnitEntity> = emptyList(),
    val activeIncident: IncidentEntity? = null,
    val bleMeshState: BleMeshState = BleMeshState(),
    val isSendingSos: Boolean = false,
    val isReceivingEmergency: Boolean = false,
    val isRefreshing: Boolean = false,
    val username: String? = null,
    val role: String? = null,
    val userDisplayId: String? = null,
    val isWifiHotspotBroadcasting: Boolean = false,
    val vibrationAlertsEnabled: Boolean = true,
    val unreadNotificationCount: Int = 0,
    /** An SOS is being chosen or is counting down, on this screen or any other. */
    val isSosPending: Boolean = false
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val sosCoordinator: SosCoordinator,
    private val citizenSosTracker: CitizenSosTracker,
    private val networkMonitor: NetworkMonitor,
    private val wifiHotspotMonitor: WifiHotspotMonitor,
    private val telemetryRepository: TelemetryRepository,
    private val incidentRepository: IncidentRepository,
    private val responderRepository: ResponderRepository,
    private val emergencyTypeRepository: EmergencyTypeRepository,
    private val locationRepository: LocationRepository,
    private val authRepository: AuthRepository,
    private val notificationRepository: NotificationRepository,
    private val bleMeshManager: BleMeshManager,
    private val relayScheduler: BleRelayScheduler,
    private val serverConfigManager: ServerConfigManager,
    private val emergencyPreferencesManager: EmergencyPreferencesManager,
    checkInManager: CheckInManager
) : ViewModel() {

    val checkInTimer: StateFlow<CheckInTimer?> = checkInManager.timer

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var incidentsInitialized = false
    private val knownIncidentIds = mutableSetOf<String>()
    private var receivingResetJob: Job? = null

    init {
        // BleMeshService owns radio/transport lifecycle. ViewModels only observe
        // state and request relay pulses, avoiding duplicate scanner/advertiser
        // start work whenever the Home screen is recreated.

        viewModelScope.launch {
            try {
                responderRepository.getResponders()
            } catch (_: Exception) {
                // Room continues to provide the latest cached responder list.
            }
        }

        viewModelScope.launch {
            responderRepository.getRespondersFlow().collect { responders ->
                _uiState.update { it.copy(responders = responders) }
            }
        }

        viewModelScope.launch {
            serverConfigManager.transmissionMode.collect { mode ->
                _uiState.update { it.copy(transmissionMode = mode) }
            }
        }

        viewModelScope.launch {
            emergencyPreferencesManager.preferences.collect { preferences ->
                _uiState.update { it.copy(vibrationAlertsEnabled = preferences.vibrationAlert) }
            }
        }

        viewModelScope.launch {
            sosCoordinator.state.collect { sos ->
                _uiState.update {
                    it.copy(
                        isSendingSos = sos.isSending,
                        isSosPending = sos.countdown != null || sos.pickerSecondsRemaining != null
                    )
                }
            }
        }

        viewModelScope.launch {
            citizenSosTracker.activeIncident.collect { incident ->
                _uiState.update { it.copy(activeIncident = incident) }
            }
        }

        viewModelScope.launch {
            notificationRepository.getUnreadCount().collect { count ->
                _uiState.update { it.copy(unreadNotificationCount = count) }
            }
        }

        viewModelScope.launch {
            bleMeshManager.meshState.collect { meshState ->
                _uiState.update { it.copy(bleMeshState = meshState) }
            }
        }

        viewModelScope.launch {
            wifiHotspotMonitor.isHotspotActive.collect { active ->
                _uiState.update { it.copy(isWifiHotspotBroadcasting = active) }
            }
        }

        viewModelScope.launch {
            combine(
                authRepository.username,
                authRepository.userRole,
                authRepository.userDisplayId
            ) { name, role, id ->
                Triple(name, role, id)
            }.collect { (name, role, id) ->
                _uiState.update {
                    it.copy(
                        username = name,
                        role = role,
                        userDisplayId = id
                    )
                }
            }
        }

        viewModelScope.launch {
            networkMonitor.isOnline.collect { isOnline ->
                _uiState.update { it.copy(isOnline = isOnline) }
            }
        }

        viewModelScope.launch {
            relayScheduler
                .observeUndeliveredMessageCount()
                .distinctUntilChanged()
                .collect { pending ->
                    BleMeshLog.d("PENDING_DELIVERY_COUNT", "pending" to pending)
                    _uiState.update { it.copy(pendingPacketCount = pending) }
                }
        }

        viewModelScope.launch {
            _uiState.whileObserved(locationRepository.getLocationUpdates()).collect { location ->
                _uiState.update { it.copy(userLocation = location) }
            }
        }

        viewModelScope.launch {
            incidentRepository
                .getRecentIncidents(
                    CITIZEN_INCIDENT_WORKING_SET
                )
                .distinctUntilChanged()
                .collect { incidents ->
                    val incomingIncident = incidentsInitialized && incidents.any {
                        knownIncidentIds.add(it.logicalId.ifBlank { it.incidentId }).not()
                    }
                    incidents.forEach { knownIncidentIds.add(it.logicalId.ifBlank { it.incidentId }) }
                    incidentsInitialized = true
                    if (incomingIncident) {
                        receivingResetJob?.cancel()
                        _uiState.update { it.copy(isReceivingEmergency = true) }
                        receivingResetJob = viewModelScope.launch {
                            delay(2_000L)
                            _uiState.update { it.copy(isReceivingEmergency = false) }
                        }
                    }
                    _uiState.update { it.copy(incidents = incidents) }
                }
        }

        viewModelScope.launch {
            emergencyTypeRepository.getActiveEmergencyTypesFlow().collect { types ->
                val options = types.toEmergencyTypeOptions()

                val currentCode = _uiState.value.selectedEmergencyTypeCode
                val selectedCode = if (
                    options.any { it.code.equals(currentCode, ignoreCase = true) }
                ) {
                    currentCode
                } else {
                    options.first().code
                }

                _uiState.update {
                    it.copy(
                        emergencyTypes = options,
                        selectedEmergencyTypeCode = selectedCode
                    )
                }
            }
        }

        viewModelScope.launch {
            emergencyTypeRepository.refreshEmergencyTypes()
        }
    }

    fun selectEmergencyType(code: String) {
        if (_uiState.value.isSendingSos || _uiState.value.isRefreshing) return

        _uiState.update {
            it.copy(selectedEmergencyTypeCode = code)
        }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return

        _uiState.update { it.copy(isRefreshing = true) }

        viewModelScope.launch {
            try {
                emergencyTypeRepository.refreshEmergencyTypes()
                try { responderRepository.getResponders() } catch (_: Exception) {}

                if (!ServerConfigManager.isBleOnlyActive && _uiState.value.isOnline) {
                    try { incidentRepository.fetchRemoteIncidents() } catch (_: Exception) {}
                }

                // The foreground service owns discovery/advertising. A refresh
                // only needs to nudge the shared relay scheduler.
                bleMeshManager.requestImmediateRelayPulse()
            } catch (_: Exception) {
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun selectTransmissionMode(mode: TransmissionMode) {
        // Update Compose immediately so the selected policy, route summary, and status
        // chip react on the same tap. DataStore persistence follows in the coroutine.
        _uiState.update { it.copy(transmissionMode = mode) }

        viewModelScope.launch {
            BleMeshLog.i("UI_TRANSPORT_MODE_SELECTED", "mode" to mode.name)
            serverConfigManager.setTransmissionMode(mode)

            when (mode) {
                TransmissionMode.AUTO, TransmissionMode.FORCE_BLE_MESH -> {
                    // The foreground service remains the single transport owner;
                    // changing policy only needs an immediate scheduler pulse.
                    bleMeshManager.requestImmediateRelayPulse()
                }

                TransmissionMode.FORCE_INTERNET -> {
                    // Keep the relay listener alive for emergency-network continuity, but new
                    // citizen-originated reports are routed directly by the repository policy.
                }
            }
        }
    }

    /** Opens the cancel window for the exact type released on the joystick. */
    fun startSosCountdown(emergencyTypeCode: String) {
        selectEmergencyType(emergencyTypeCode)
        val label = _uiState.value.emergencyTypes.firstOrNull {
            it.code.equals(emergencyTypeCode, ignoreCase = true)
        }?.displayName ?: emergencyTypeCode.lowercase().replaceFirstChar { it.titlecase() }
        sosCoordinator.startCountdown(emergencyTypeCode, label)
    }

    /** Starts location sharing for an SOS that was sent before location was allowed. */
    fun onLocationPermissionGranted() = citizenSosTracker.retry()

    companion object {
        /**
         * Citizen SOS needs the current/near-recent incident context, not an unbounded archive.
         */
        private const val CITIZEN_INCIDENT_WORKING_SET = 100
    }
}
