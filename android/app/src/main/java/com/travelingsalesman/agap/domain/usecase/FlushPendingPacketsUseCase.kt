package com.travelingsalesman.agap.domain.usecase

import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.sync.ThrottleConfig
import com.travelingsalesman.agap.core.sync.QueuedUploadRateLimiter
import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.data.local.dao.RelayDao
import com.travelingsalesman.agap.data.local.entity.MeshDeliveryEventEntity
import com.travelingsalesman.agap.data.remote.dto.TargetIdDto
import com.travelingsalesman.agap.data.remote.dto.TelemetryUplinkRequest
import com.travelingsalesman.agap.data.repository.TelemetryRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.net.HttpURLConnection.HTTP_BAD_REQUEST
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@Singleton
class FlushPendingPacketsUseCase @Inject constructor(
    private val telemetryRepository: TelemetryRepository,
    private val authTokenManager: AuthTokenManager,
    private val serverConfigManager: ServerConfigManager,
    private val relayDao: RelayDao,
    private val uploadRateLimiter: QueuedUploadRateLimiter
) {
    private val flushMutex = Mutex()
    private var lastRefusal: TimeMark? = null

    suspend fun hasPendingPackets(): Boolean =
        telemetryRepository.hasPendingPackets()

    suspend fun flushMeshDeliveryEvents(): Result<Int> {
        if (serverConfigManager.getTransmissionMode() == TransmissionMode.FORCE_BLE_MESH) {
            BleMeshLog.i("MESH_EVENT_UPLOAD_SKIPPED_BLE_ONLY")
            return Result.Success(0)
        }
        return telemetryRepository.flushUnsyncedMeshDeliveryEvents()
    }

    /**
     * Flushes BLE-to-cloud gateway packets sequentially.
     *
     * Important guarantees:
     *  - FORCE_BLE_MESH never touches the network.
     *  - packets are deleted only after a confirmed server success.
     *  - a packet the server refuses (HTTP 400) is kept, but moves behind all others, so it
     *    never blocks an SOS. Any other failure would hit the next packet too, so it stops the run.
     *  - consecutive queued uploads are separated by 30 seconds.
     *  - only one flush can run in-process at a time.
     *  - the queue is re-read after every upload so packets arriving while the
     *    worker is active are picked up in the same run when capacity remains.
     *
     * @param retryRefused also sends refused packets again once all others are out, because
     * the server may have been updated. Has no effect soon after a refusal.
     * @return how many packets the server accepted or refused, or -1 when a packet exhausted
     * its retries and the caller should schedule/retry later.
     */
    suspend operator fun invoke(
        jitterOnStart: Boolean = false,
        maxItems: Int = ThrottleConfig.BATCH_SIZE,
        retryRefused: Boolean = false
    ): Int = flushMutex.withLock {
        if (serverConfigManager.getTransmissionMode() == TransmissionMode.FORCE_BLE_MESH) {
            BleMeshLog.i("UPLINK_FLUSH_SKIPPED_BLE_ONLY")
            return@withLock 0
        }

        if (jitterOnStart) {
            val jitter = Random.nextLong(0, ThrottleConfig.MAX_RECONNECT_JITTER_MS + 1)
            if (jitter > 0L) {
                BleMeshLog.d("UPLINK_FLUSH_JITTER", "delayMs" to jitter)
                delay(jitter)
            }
        }

        var flushedCount = 0
        var refusedCount = 0

        while (flushedCount + refusedCount < maxItems.coerceAtLeast(1)) {
            if (serverConfigManager.getTransmissionMode() == TransmissionMode.FORCE_BLE_MESH) {
                BleMeshLog.i(
                    "UPLINK_FLUSH_PAUSED_MODE_CHANGED",
                    "flushed" to flushedCount
                )
                break
            }

            val packet = telemetryRepository.getNextPendingPacket() ?: break
            if (packet.isRefused && !(retryRefused && isRefusedRetryDue())) break
            BleMeshLog.i(
                "UPLINK_PACKET_START",
                "token" to BleMeshLog.token(packet.packetHash),
                "hop" to packet.hopCount,
                "position" to (flushedCount + refusedCount + 1)
            )

            val cameFromBle = packet.targetId.startsWith("BLE-")
            val request = TelemetryUplinkRequest(
                incidentUuid = packet.incidentUuid,
                packetUuid = packet.packetUuid,
                packetHash = packet.packetHash,
                targetId = TargetIdDto(raw = packet.targetId),
                incidentType = packet.emergencyType,
                channel = if (cameFromBle) "BLE_MESH" else "ONLINE",
                deliveryPath = if (cameFromBle) "BLE_CLOUD_SHORTCUT" else "DIRECT_UPLINK",
                latitude = packet.latitude,
                longitude = packet.longitude,
                gpsAccuracy = packet.gpsAccuracy,
                hopCount = packet.hopCount,
                aesPayload = packet.encryptedPayload,
                // Preserve the original registered opaque identity. Legacy v2
                // packets remain anonymous; never attribute them to this gateway.
                senderDeviceId = packet.originDeviceId.orEmpty(),
                // A newer position replaces the waiting row but keeps its createdAt, so the
                // SOS does not appear to have started later than it did.
                timestamp = Instant.ofEpochMilli(minOf(packet.timestamp, packet.createdAt)).toString(),
                locationObservedAt = Instant.ofEpochMilli(packet.timestamp).toString()
            )

            var attempts = 0
            var uploaded = false
            var refused = false

            while (attempts < ThrottleConfig.MAX_RETRY_ATTEMPTS && !uploaded && !refused) {
                if (serverConfigManager.getTransmissionMode() == TransmissionMode.FORCE_BLE_MESH) {
                    BleMeshLog.i(
                        "UPLINK_PACKET_ABORTED_BLE_ONLY",
                        "token" to BleMeshLog.token(packet.packetHash)
                    )
                    return@withLock flushedCount + refusedCount
                }

                attempts++
                val result = uploadRateLimiter.runWithSpacing(
                    label = "gateway"
                ) {
                    telemetryRepository.sendUplink(request)
                }

                when (result) {
                    is Result.Success -> {
                        telemetryRepository.recordMeshDeliveryEvent(
                            MeshDeliveryEventEntity(
                                packetHash = packet.packetHash,
                                packetType = "SOS",
                                eventType = "UPLINKED",
                                latitude = packet.latitude,
                                longitude = packet.longitude,
                                hopCount = packet.hopCount,
                                syncedAt = System.currentTimeMillis()
                            )
                        )
                        val finished = telemetryRepository.deleteUploadedPacket(packet)

                        // This device has now completed its BLE -> cloud gateway duty
                        // for the token. Other offline phones may still carry their own
                        // copies until they hear a response or their relay TTL expires.
                        // A newer position that arrived meanwhile stays queued.
                        if (finished) relayDao.removeUploadedFromQueue(packet.packetHash)

                        flushedCount++
                        uploaded = true
                        BleMeshLog.i(
                            "UPLINK_PACKET_SUCCESS",
                            "token" to BleMeshLog.token(packet.packetHash),
                            "attempt" to attempts,
                            "flushed" to flushedCount
                        )
                    }

                    is Result.Error -> {
                        refused = (result.exception as? HttpException)?.code() == HTTP_BAD_REQUEST
                        BleMeshLog.w(
                            if (refused) "UPLINK_PACKET_REFUSED" else "UPLINK_PACKET_ATTEMPT_FAILED",
                            "token" to BleMeshLog.token(packet.packetHash),
                            "attempt" to attempts,
                            "message" to result.message
                        )
                        if (!refused && attempts < ThrottleConfig.MAX_RETRY_ATTEMPTS) {
                            val backoff = ThrottleConfig.RETRY_BASE_DELAY_MS * (1 shl (attempts - 1))
                            delay(backoff)
                        }
                    }

                    Result.Loading -> Unit
                }
            }

            if (refused) {
                telemetryRepository.moveRefusedPacketBack(packet)
                lastRefusal = TimeSource.Monotonic.markNow()
                refusedCount++
            } else if (!uploaded) {
                BleMeshLog.w(
                    "UPLINK_PACKET_RETRY_LATER",
                    "token" to BleMeshLog.token(packet.packetHash),
                    "attempts" to attempts
                )
                return@withLock -1
            }

        }

        if (flushedCount + refusedCount == 0) {
            BleMeshLog.d("UPLINK_QUEUE_EMPTY")
        } else {
            BleMeshLog.i("UPLINK_FLUSH_DONE", "flushed" to flushedCount, "refused" to refusedCount)
        }
        flushedCount + refusedCount
    }

    private fun isRefusedRetryDue(): Boolean =
        lastRefusal?.let { it.elapsedNow() >= ThrottleConfig.REFUSED_RETRY_INTERVAL } ?: true
}
