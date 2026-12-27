package com.travelingsalesman.agap.core.sos

import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.LocalIncidentReportEntity

/**
 * The one incident a citizen device may track. This is deliberately derived
 * from a locally persisted QUICK_SOS rather than the global incident list.
 */
internal data class CitizenOwnedSosSelection(
    val trackingId: String,
    val incident: IncidentEntity?,
    /** Identity and type of the original SOS packet, reused for mesh location updates. */
    val transportToken: String?,
    val emergencyType: String
)

/**
 * Selects the most recent persisted SOS from this device.
 *
 * A matching terminal server incident stops tracking; we deliberately do not
 * fall back to an older report because that could restart a stale SOS session.
 * A not-yet-synced report can use its persisted transport token for the
 * mesh-only tracking path, but a synced report without a current incident
 * record is not assumed to still be active.
 */
internal fun resolveCitizenOwnedSos(
    reports: List<LocalIncidentReportEntity>,
    incidents: List<IncidentEntity>
): CitizenOwnedSosSelection? {
    val latestReport = reports
        .asSequence()
        .filter {
            it.submissionType.equals("QUICK_SOS", ignoreCase = true)
        }
        .maxByOrNull { it.observedTimestampMs }
        ?: return null

    val linkedIncident = incidents.firstOrNull { incident ->
        latestReport.matchesIncident(incident)
    }

    if (linkedIncident != null) {
        if (linkedIncident.status.uppercase() in CITIZEN_TERMINAL_INCIDENT_STATUSES) {
            return null
        }

        return CitizenOwnedSosSelection(
            trackingId = linkedIncident.serverIncidentId?.toString()
                ?: linkedIncident.incidentId,
            incident = linkedIncident,
            transportToken = latestReport.transportToken.takeIf { it.isNotBlank() },
            emergencyType = latestReport.emergencyType
        )
    }

    if (latestReport.syncState.uppercase() !in CITIZEN_PENDING_REPORT_STATES) {
        return null
    }

    val persistedTrackingId = latestReport.logicalId
        .takeIf { it.isNotBlank() }
        ?: latestReport.transportToken.takeIf { it.isNotBlank() }
        ?: return null

    return CitizenOwnedSosSelection(
        trackingId = persistedTrackingId,
        incident = null,
        transportToken = latestReport.transportToken.takeIf { it.isNotBlank() },
        emergencyType = latestReport.emergencyType
    )
}

private fun LocalIncidentReportEntity.matchesIncident(
    incident: IncidentEntity
): Boolean {
    val serverIdMatches = serverIncidentId?.let { serverId ->
        incident.serverIncidentId == serverId || incident.incidentId == serverId.toString()
    } ?: false

    return serverIdMatches ||
        transportToken.isNotBlank() && (
            incident.packetHash == transportToken ||
                incident.logicalId == transportToken
            ) ||
        logicalId.isNotBlank() && logicalId == incident.logicalId
}

private val CITIZEN_TERMINAL_INCIDENT_STATUSES =
    setOf("RESOLVED", "CANCELLED", "FALSE_ALARM")

private val CITIZEN_PENDING_REPORT_STATES =
    setOf("PENDING", "PENDING_INTERNET", "QUEUED_OFFLINE", "BLE_ONLY")
