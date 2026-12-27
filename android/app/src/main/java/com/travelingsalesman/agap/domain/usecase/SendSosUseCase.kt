package com.travelingsalesman.agap.domain.usecase

import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.data.remote.dto.TelemetryUplinkResponse
import com.travelingsalesman.agap.data.repository.SubmitReportParams
import com.travelingsalesman.agap.domain.model.LocationSource
import javax.inject.Inject

class SendSosUseCase @Inject constructor(
    private val submitIncidentReportUseCase: SubmitIncidentReportUseCase
) {
    /** Without a position the SOS still goes out, marked [LocationSource.UNKNOWN]. */
    suspend operator fun invoke(
        emergencyType: String,
        latitude: Double?,
        longitude: Double?,
        accuracyMeters: Float?,
        isOnline: Boolean,
        forcedMode: TransmissionMode? = null,
        description: String = "",
        reportUuid: String? = null,
        transportToken: String? = null
    ): Result<TelemetryUplinkResponse> {
        val mode = forcedMode ?: TransmissionMode.AUTO

        val hasPosition = latitude != null && longitude != null

        val params = SubmitReportParams(
            emergencyType = emergencyType,
            submissionType = "QUICK_SOS",
            subjectRelation = "SELF",
            immediateDanger = true,
            locationSource = if (hasPosition) LocationSource.GPS else LocationSource.UNKNOWN,
            latitude = latitude.takeIf { hasPosition },
            longitude = longitude.takeIf { hasPosition },
            accuracyMeters = accuracyMeters.takeIf { hasPosition },
            description = description,
            isOnline = isOnline,
            transmissionMode = mode,
            reportUuid = reportUuid,
            transportTokenHex = transportToken
        )

        return when (val res = submitIncidentReportUseCase(params)) {
            is Result.Success -> Result.Success(
                TelemetryUplinkResponse(
                    success = true,
                    message = res.data.message,
                    incidentId = res.data.serverIncidentId?.toString() ?: res.data.logicalId
                )
            )
            is Result.Error -> Result.Error(res.exception)
            is Result.Loading -> Result.Loading
        }
    }
}
