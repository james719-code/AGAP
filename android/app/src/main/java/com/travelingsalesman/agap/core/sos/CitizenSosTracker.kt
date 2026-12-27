package com.travelingsalesman.agap.core.sos

import android.content.Context
import com.travelingsalesman.agap.core.bluetooth.ActiveSosStore
import com.travelingsalesman.agap.core.bluetooth.CitizenSosTelemetryService
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.repository.IncidentReportRepository
import com.travelingsalesman.agap.data.repository.IncidentRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

/**
 * Starts and stops location sharing for this citizen's own SOS, whichever screen is open.
 *
 * The incident cache is intentionally *not* a source of ownership: it can contain incidents
 * from every citizen. A tracking session is started only after a persisted QUICK_SOS from this
 * device selects the incident or its local transport token. If that proof disappears or the
 * selected incident is terminal, the foreground tracker is stopped immediately.
 */
@Singleton
class CitizenSosTracker @Inject constructor(
    private val authTokenManager: AuthTokenManager,
    private val incidentRepository: IncidentRepository,
    private val incidentReportRepository: IncidentReportRepository,
    private val activeSosStore: ActiveSosStore,
    @ApplicationContext private val context: Context
) {
    private val _activeIncident = MutableStateFlow<IncidentEntity?>(null)
    val activeIncident: StateFlow<IncidentEntity?> = _activeIncident.asStateFlow()

    private var selection: CitizenOwnedSosSelection? = null
    private var isLoaded = false
    private var isReconciled = false

    /** Runs for the life of the app. Waits for role, incidents and local SOS history to load. */
    suspend fun run() {
        combine(
            authTokenManager.userRole,
            incidentRepository.getRecentIncidents(INCIDENT_WORKING_SET),
            incidentReportRepository.getRecentLocalSosHistoryFlow(SOS_HISTORY_WORKING_SET)
        ) { role, incidents, reports ->
            if (role.equals("CITIZEN", ignoreCase = true)) resolveCitizenOwnedSos(reports, incidents) else null
        }.collect(::update)
    }

    /** Tries again after location permission was granted. */
    @Synchronized
    fun retry() {
        if (isLoaded && !isReconciled) reconcile()
    }

    @Synchronized
    private fun update(next: CitizenOwnedSosSelection?) {
        val isSame = isLoaded && next?.trackingId == selection?.trackingId &&
            next?.transportToken == selection?.transportToken
        selection = next
        isLoaded = true
        _activeIncident.value = next?.incident
        if (!isSame || !isReconciled) reconcile()
    }

    private fun reconcile() {
        val current = selection
        if (current == null) {
            activeSosStore.clear()
            CitizenSosTelemetryService.stopTracking(context)
            isReconciled = true
            return
        }
        current.transportToken?.let { activeSosStore.start(it, current.emergencyType) }
        // False without location permission or while Android blocks a background start.
        isReconciled = CitizenSosTelemetryService.startTracking(
            context = context,
            incidentId = current.trackingId,
            transportToken = current.transportToken,
            emergencyType = current.emergencyType
        )
    }

    private companion object {
        const val INCIDENT_WORKING_SET = 100

        /** The local SOS ledger is the ownership proof for location tracking. */
        const val SOS_HISTORY_WORKING_SET = 200
    }
}
