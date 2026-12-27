package com.travelingsalesman.agap.core.bluetooth

import com.travelingsalesman.agap.data.local.dao.RelayDao
import com.travelingsalesman.agap.data.local.dao.ReportDao
import javax.inject.Inject

/**
 * Repeats an open SOS over the mesh while the person stays still. Packets expire after two
 * hours, but someone who is trapped may need help for much longer. Runs from the relay
 * service, which Android allows to start after a phone restart, and needs no location access.
 */
class SosKeepAlive @Inject constructor(
    private val store: ActiveSosStore,
    private val locationRelay: SosLocationRelay,
    private val relayDao: RelayDao,
    private val reportDao: ReportDao
) {
    /** Returns true when a repeat was queued. Safe to call often. */
    suspend fun repeatIfDue(originDeviceId: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        val sos = store.active() ?: return false
        if (relayDao.isTokenTerminal(sos.transportToken)) {
            store.clear()
            return false
        }
        if (sos.isOnServer) return false

        val report = reportDao.getReportByToken(sos.transportToken) ?: return false
        // Internet-only mode promises that the report is not relayed by other phones.
        if (report.syncState == "PENDING_INTERNET") return false
        if (!SosLocationRelay.isResendDue(nowMs - sos.lastSentAtMs, nowMs - report.observedTimestampMs)) return false

        val hasMoved = sos.latitude != null && sos.longitude != null
        // The server already has the original SOS once it has given the report an ID.
        if (!hasMoved && report.serverIncidentId != null) return false
        val latitude = if (hasMoved) sos.latitude else report.latitude
        val longitude = if (hasMoved) sos.longitude else report.longitude

        val queued = locationRelay.send(
            transportTokenHex = sos.transportToken,
            emergencyType = sos.emergencyType,
            originDeviceId = originDeviceId,
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = sos.accuracyMeters,
            nowMs = nowMs
        )
        if (queued) store.recordRepeated(sos.transportToken, nowMs)
        return queued
    }
}
