package com.travelingsalesman.agap.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

/** See docs/features/check-in-timer.md. */
interface CheckInApiService {
    @GET("check-in-timers")
    suspend fun latest(): Response<CheckInReplyDto>

    @POST("check-in-timers")
    suspend fun arm(@Body request: ArmCheckInDto): Response<CheckInReplyDto>

    @POST("check-in-timers/{uuid}/check-in")
    suspend fun checkIn(@Path("uuid") reportUuid: String): Response<CheckInReplyDto>

    @PUT("check-in-timers/{uuid}/extend")
    suspend fun extend(@Path("uuid") reportUuid: String, @Body request: ExtendCheckInDto): Response<CheckInReplyDto>

    @PUT("check-in-timers/{uuid}/location")
    suspend fun updateLocation(@Path("uuid") reportUuid: String, @Body request: CheckInPositionDto): Response<CheckInReplyDto>
}

@Serializable
data class ArmCheckInDto(
    @SerialName("report_uuid") val reportUuid: String,
    @SerialName("transport_token") val transportToken: String,
    @SerialName("emergency_type") val emergencyType: String,
    @SerialName("due_at") val dueAt: String,
    @SerialName("note") val note: String = "",
    @SerialName("latitude") val latitude: Double? = null,
    @SerialName("longitude") val longitude: Double? = null,
    @SerialName("gps_accuracy_meters") val gpsAccuracyMeters: Float? = null,
    @SerialName("location_observed_at") val locationObservedAt: String? = null
)

@Serializable
data class ExtendCheckInDto(@SerialName("due_at") val dueAt: String)

@Serializable
data class CheckInPositionDto(
    @SerialName("latitude") val latitude: Double,
    @SerialName("longitude") val longitude: Double,
    @SerialName("gps_accuracy_meters") val gpsAccuracyMeters: Float? = null,
    @SerialName("location_observed_at") val locationObservedAt: String? = null
)

@Serializable
data class CheckInReplyDto(
    @SerialName("timer") val timer: CheckInTimerDto? = null,
    @SerialName("server_timer") val serverTimer: ServerTimerDto = ServerTimerDto(),
    @SerialName("code") val code: String? = null
)

@Serializable
data class ServerTimerDto(@SerialName("running") val running: Boolean = false)

@Serializable
data class CheckInTimerDto(
    @SerialName("report_uuid") val reportUuid: String,
    @SerialName("transport_token") val transportToken: String,
    @SerialName("status") val status: String,
    @SerialName("due_at") val dueAt: String,
    @SerialName("emergency_type") val emergencyType: String,
    @SerialName("note") val note: String? = null,
    @SerialName("latitude") val latitude: Double? = null,
    @SerialName("longitude") val longitude: Double? = null,
    @SerialName("gps_accuracy_meters") val gpsAccuracyMeters: Float? = null,
    @SerialName("location_observed_at") val locationObservedAt: String? = null
)
