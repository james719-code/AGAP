package com.travelingsalesman.agap.core.sos

import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.bluetooth.BleMeshManager
import com.travelingsalesman.agap.core.network.NetworkMonitor
import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.core.util.UserMessageResolver
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.domain.usecase.SendSosUseCase
import com.travelingsalesman.agap.location.EmergencyLocationFix
import com.travelingsalesman.agap.location.LocationRepository
import javax.inject.Inject

/** Sends one SOS over the chosen route and returns what to tell the person. */
class SosSender @Inject constructor(
    private val sendSosUseCase: SendSosUseCase,
    private val networkMonitor: NetworkMonitor,
    private val serverConfigManager: ServerConfigManager,
    private val locationRepository: LocationRepository,
    private val bleMeshManager: BleMeshManager
) {
    suspend fun send(emergencyCode: String, label: String, fix: EmergencyLocationFix): String {
        val mode = serverConfigManager.getTransmissionMode()
        val isOnline = networkMonitor.isOnline.value
        BleMeshLog.i(
            "SOS_DISPATCH_REQUEST",
            "mode" to mode.name,
            "onlineObserved" to isOnline,
            "emergency" to emergencyCode
        )

        // A missing location never blocks the SOS, and is never sent as 0.0, 0.0.
        val hasFix = fix.latitude != null && fix.longitude != null
        val fallback = if (hasFix) null else locationRepository.currentLocation.value
        val latitude = if (hasFix) fix.latitude else fallback?.latitude
        val longitude = if (hasFix) fix.longitude else fallback?.longitude
        val locationNotice = when {
            latitude == null || longitude == null -> NO_LOCATION_NOTICE
            !hasFix || fix.isLastKnown -> LAST_KNOWN_LOCATION_NOTICE
            else -> null
        }

        val result = sendSosUseCase(
            emergencyType = emergencyCode,
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = fix.accuracyMeters,
            isOnline = isOnline,
            forcedMode = mode
        )
        return when (result) {
            is Result.Success -> {
                BleMeshLog.i(
                    "SOS_DISPATCH_SUCCESS",
                    "mode" to mode.name,
                    "incidentPresent" to !result.data.incidentId.isNullOrEmpty()
                )
                if (mode == TransmissionMode.FORCE_BLE_MESH || (mode == TransmissionMode.AUTO && !isOnline)) {
                    bleMeshManager.requestImmediateRelayPulse()
                }
                listOfNotNull(
                    result.data.message ?: "$label SOS sent to emergency command.",
                    locationNotice
                ).joinToString(" ")
            }

            is Result.Error -> {
                BleMeshLog.e(
                    "SOS_DISPATCH_FAILED",
                    "mode" to mode.name,
                    "errorType" to result.exception::class.java.simpleName,
                    error = result.exception
                )
                UserMessageResolver.safe(
                    result.message,
                    "SOS could not be sent online. It remains saved and will retry automatically."
                )
            }

            Result.Loading -> "Sending $label SOS."
        }
    }

    private companion object {
        const val NO_LOCATION_NOTICE =
            "Your location was not included. AGAP will add it when it is found. Keep location turned on."
        const val LAST_KNOWN_LOCATION_NOTICE =
            "No live GPS fix was available, so your last known position was sent."
    }
}
