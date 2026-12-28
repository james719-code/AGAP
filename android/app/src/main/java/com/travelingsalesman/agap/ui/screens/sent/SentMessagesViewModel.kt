package com.travelingsalesman.agap.ui.screens.sent

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.travelingsalesman.agap.core.bluetooth.BleMeshManager
import com.travelingsalesman.agap.core.util.UserMessageResolver
import com.travelingsalesman.agap.core.bluetooth.BleRelayScheduler
import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.LocalIncidentReportEntity
import com.travelingsalesman.agap.data.local.entity.MeshDeliveryEventEntity
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import com.travelingsalesman.agap.data.local.entity.PendingPacketEntity
import com.travelingsalesman.agap.data.local.entity.RelayQueueEntity
import com.travelingsalesman.agap.data.repository.EmergencyTypeRepository
import com.travelingsalesman.agap.data.repository.IncidentReportRepository
import com.travelingsalesman.agap.data.repository.IncidentRepository
import com.travelingsalesman.agap.data.repository.NotificationRepository
import com.travelingsalesman.agap.data.repository.TelemetryRepository
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.components.toEmergencyTypeOptions
import com.travelingsalesman.agap.worker.UplinkFlushWorker
import kotlinx.coroutines.isActive
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.travelingsalesman.agap.data.repository.AuthRepository
import kotlinx.coroutines.CancellationException

import kotlinx.coroutines.flow.onStart
import timber.log.Timber

data class SentMessagesUiState(
    val mySosHistory: List<LocalIncidentReportEntity> = emptyList(),
    val relayedEvents: List<MeshDeliveryEventEntity> = emptyList(),

    /** SOS of other people that this phone still has to upload. Its own are in [mySosHistory]. */
    val waitingUploads: List<PendingPacketEntity> = emptyList(),
    val receivedIncidents: List<IncidentEntity> = emptyList(),
    val meshQueue: List<RelayQueueEntity> = emptyList(),
    val announcements: List<NotificationEntity> = emptyList(),
    val adminAlerts: List<AdminAlertEntity> = emptyList(),
    val userRole: String = "CITIZEN",

    /** Distinct logical messages that still have neither cloud nor peer delivery. */
    val pendingDeliveryCount: Int = 0,

    /** Distinct packets with a confirmed outbound GATT delivery event. */
    val relayedCount: Int = 0,
    val unreadNotificationCount: Int = 0,
    val isRefreshing: Boolean = false,
    val feedbackMessage: String? = null
)

private data class SentSnapshot(
    val localReports: List<LocalIncidentReportEntity>,
    val pending: List<PendingPacketEntity>,
    val incidents: List<IncidentEntity>,
    val meshQueue: List<RelayQueueEntity>,
    val relayedEvents: List<MeshDeliveryEventEntity>,
    val announcements: List<NotificationEntity>,
    val adminAlerts: List<AdminAlertEntity>,
    val pendingDeliveryCount: Int
)

@HiltViewModel
class SentMessagesViewModel @Inject constructor(
    private val telemetryRepository: TelemetryRepository,
    private val incidentRepository: IncidentRepository,
    private val incidentReportRepository: IncidentReportRepository,
    private val notificationRepository: NotificationRepository,
    private val authRepository: AuthRepository,
    emergencyTypeRepository: EmergencyTypeRepository,
    @ApplicationContext private val appContext: Context,
    private val bleMeshManager: BleMeshManager,
    private val relayScheduler: BleRelayScheduler
) : ViewModel() {

    private val _uiState = MutableStateFlow(SentMessagesUiState())
    val uiState: StateFlow<SentMessagesUiState> = _uiState.asStateFlow()

    val emergencyTypes: StateFlow<List<EmergencyTypeOption>> = emergencyTypeRepository.getActiveEmergencyTypesFlow()
        .map { it.toEmergencyTypeOptions() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), defaultEmergencyTypeOptions())

    private var autoSyncJob: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch {
            authRepository.userRole.collect { role ->
                _uiState.update { it.copy(userRole = role ?: "CITIZEN") }
            }
        }
        
        viewModelScope.launch {
            notificationRepository.getUnreadCount().collect { count ->
                _uiState.update { it.copy(unreadNotificationCount = count) }
            }
        }

        viewModelScope.launch {
            val historyFlow = combine(
                incidentReportRepository.getRecentLocalSosHistoryFlow(MESSAGE_HISTORY_LIMIT).distinctUntilChanged().onStart { emit(emptyList()) },
                telemetryRepository.getRecentPendingPacketsFlow(MESSAGE_HISTORY_LIMIT).distinctUntilChanged().onStart { emit(emptyList()) },
                incidentRepository.getRecentIncidents(MESSAGE_HISTORY_LIMIT).distinctUntilChanged().onStart { emit(emptyList()) },
                relayScheduler.observeQueuedRelays(MESSAGE_HISTORY_LIMIT).distinctUntilChanged().onStart { emit(emptyList()) },
                telemetryRepository.getSuccessfullyRelayedEventsFlow(MESSAGE_HISTORY_LIMIT).distinctUntilChanged().onStart { emit(emptyList()) }
            ) { a, b, c, d, e ->
                listOf(a, b, c, d, e)
            }

            combine(
                historyFlow,
                notificationRepository.getRecentNotifications(MESSAGE_HISTORY_LIMIT).distinctUntilChanged().onStart { emit(emptyList()) },
                notificationRepository.getAdminAlerts().distinctUntilChanged().onStart { emit(emptyList()) },
                relayScheduler.observeUndeliveredMessageCount().distinctUntilChanged().onStart { emit(0) }
            ) { historyList, notifications, alerts, undeliveredCount ->
                Timber.d("SentMessagesViewModel: Combined update. Announcements: ${notifications.size}, Alerts: ${alerts.size}")
                @Suppress("UNCHECKED_CAST")
                SentSnapshot(
                    localReports = historyList[0] as List<LocalIncidentReportEntity>,
                    pending = historyList[1] as List<PendingPacketEntity>,
                    incidents = historyList[2] as List<IncidentEntity>,
                    meshQueue = historyList[3] as List<RelayQueueEntity>,
                    relayedEvents = historyList[4] as List<MeshDeliveryEventEntity>,
                    announcements = notifications.filter { it.type == "ALERT" },
                    adminAlerts = alerts,
                    pendingDeliveryCount = undeliveredCount
                )
            }.collect { snapshot ->
                _uiState.update {
                    it.copy(
                        mySosHistory = snapshot.localReports,
                        relayedEvents = snapshot.relayedEvents,
                        waitingUploads = snapshot.pending,
                        receivedIncidents = snapshot.incidents,
                        meshQueue = snapshot.meshQueue,
                        announcements = snapshot.announcements,
                        adminAlerts = snapshot.adminAlerts,
                        pendingDeliveryCount = snapshot.pendingDeliveryCount,
                        relayedCount = bleMeshManager.meshState.value.relayedPacketCount
                    )
                }
            }
        }
        startAutoSync()
    }

    fun startAutoSync() {
        if (autoSyncJob?.isActive == true) return
        autoSyncJob = viewModelScope.launch {
            while (isActive) {
                sync()
                kotlinx.coroutines.delay(30_000L)
            }
        }
    }

    fun stopAutoSync() {
        autoSyncJob?.cancel()
        autoSyncJob = null
    }

    /** Someone pulled the list down. Only then do they see that it refreshes, and how that went. */
    fun refresh() {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true, feedbackMessage = null) }
        viewModelScope.launch {
            val problem = sync()
            _uiState.update { it.copy(isRefreshing = false, feedbackMessage = problem ?: "Up to date") }
        }
    }

    /** Sends what waits and fetches what is new. Returns what went wrong, or null. */
    private suspend fun sync(): String? = try {
        UplinkFlushWorker.enqueue(context = appContext, reason = "manual_refresh_flush")
        val incidents = incidentRepository.fetchRemoteIncidents()
        val notifications = notificationRepository.refreshNotifications()
        val alerts = notificationRepository.refreshAlerts()
        when {
            incidents is Result.Error -> incidents.message ?: UserMessageResolver.network("Refresh")
            notifications && alerts -> null
            else -> UserMessageResolver.network("Refresh")
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (e: Exception) {
        UserMessageResolver.network("Refresh", e)
    }

    fun deletePendingPacket(
        hash: String
    ) {
        viewModelScope.launch {
            telemetryRepository
                .deletePendingPacket(
                    hash
                )
        }
    }

    fun retryViaMesh(
        packet: PendingPacketEntity
    ) {
        bleMeshManager
            .startAdvertisingSosPacket(
                packet
            )

        _uiState.update {
            it.copy(
                feedbackMessage =
                    "Queued for GATT relay: " +
                            "${packet.packetHash.take(12)}..."
            )
        }
    }

    fun retryMeshQueueNow(queueId: Long) {
        viewModelScope.launch {
            relayScheduler.makeRelayEligibleNow(queueId)
            bleMeshManager.requestImmediateRelayPulse()
            _uiState.update {
                it.copy(feedbackMessage = "BLE GATT relay retry requested.")
            }
        }
    }

    fun clearFeedback() {
        _uiState.update {
            it.copy(
                feedbackMessage = null
            )
        }
    }

    override fun onCleared() {
        stopAutoSync()
        super.onCleared()
    }

    fun markAlertAsRead(id: Long) {
        viewModelScope.launch {
            try {
                notificationRepository.markAlertAsRead(id)
            } catch (_: Exception) {}
        }
    }

    fun markAsRead(id: Long) {
        viewModelScope.launch { notificationRepository.markAsRead(id) }
    }

    companion object {
        private const val MESSAGE_HISTORY_LIMIT =
            200
    }
}
