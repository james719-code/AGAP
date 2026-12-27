package com.travelingsalesman.agap.core.checkin

import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.bluetooth.BleMeshManager
import com.travelingsalesman.agap.core.network.NetworkMonitor
import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.data.local.dao.ReportDao
import com.travelingsalesman.agap.domain.usecase.SendSosUseCase
import com.travelingsalesman.agap.location.LocationRepository
import javax.inject.Inject

/** Sends the SOS for a missed check-in, under the IDs the timer was set with. */
class CheckInSosSender @Inject constructor(
    private val sendSosUseCase: SendSosUseCase,
    private val reportDao: ReportDao,
    private val locationRepository: LocationRepository,
    private val networkMonitor: NetworkMonitor,
    private val serverConfigManager: ServerConfigManager,
    private val bleMeshManager: BleMeshManager
) {
    /** Safe to repeat: an SOS that is already sent or queued is not sent again. */
    suspend fun send(timer: CheckInTimer): String {
        val stored = reportDao.getReportByUuid(timer.reportUuid)
        if (stored != null && stored.syncState != "PENDING") return SENT

        val fix = locationRepository.getBoundedLocationFix(LOCATION_TIMEOUT_MS)
        val useFix = fix.latitude != null && fix.longitude != null &&
            (fix.timestampMillis ?: 0L) >= (timer.locationAtMs ?: 0L)
        val positionAtMs = if (useFix) fix.timestampMillis else timer.locationAtMs

        val mode = serverConfigManager.getTransmissionMode()
        val result = sendSosUseCase(
            emergencyType = timer.emergencyType,
            latitude = if (useFix) fix.latitude else timer.latitude,
            longitude = if (useFix) fix.longitude else timer.longitude,
            accuracyMeters = if (useFix) fix.accuracyMeters else timer.accuracyMeters,
            isOnline = networkMonitor.canAccessDataService(),
            forcedMode = mode,
            description = missedCheckInDescription(timer, positionAtMs),
            reportUuid = timer.reportUuid,
            transportToken = timer.transportToken
        )
        if (mode != TransmissionMode.FORCE_INTERNET) bleMeshManager.requestImmediateRelayPulse()
        return when (result) {
            is Result.Success -> "You did not check in. " + (result.data.message ?: "Your SOS was sent.")
            else -> {
                BleMeshLog.w("CHECK_IN_SOS_QUEUED")
                "You did not check in. Your SOS is saved but not delivered yet. AGAP keeps trying."
            }
        }
    }

    private companion object {
        const val LOCATION_TIMEOUT_MS = 5_000L
        const val SENT = "You did not check in, so your SOS was sent."
    }
}
