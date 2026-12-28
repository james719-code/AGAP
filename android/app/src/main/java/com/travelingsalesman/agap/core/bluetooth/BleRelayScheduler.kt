package com.travelingsalesman.agap.core.bluetooth

import com.travelingsalesman.agap.data.local.dao.RelayDao
import com.travelingsalesman.agap.data.local.entity.PendingPacketEntity
import com.travelingsalesman.agap.data.local.entity.RelayQueueEntity
import com.travelingsalesman.agap.data.local.entity.SeenMeshPacketEntity
import com.travelingsalesman.agap.domain.model.LocationSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BleRelayScheduler @Inject constructor(
    private val relayDao: RelayDao
) {
    companion object {
        const val MAX_HOP = 15
        const val SOS_REPORT_TTL_MS = 7_200_000L // 2 hours
        const val ACK_STATUS_TTL_MS = 3_600_000L // 1 hour

        const val PRIORITY_LOCAL_SOS = 100
        const val PRIORITY_ACK = 95
        const val PRIORITY_CRITICAL_STATUS = 90
        const val PRIORITY_RELAYED_SOS = 80
        const val PRIORITY_LOCAL_REPORT = 70
        const val PRIORITY_RELAYED_REPORT = 60

        /** Further copies of a reply or a report, once a neighbour has it. They must not hold up an SOS. */
        const val PRIORITY_FURTHER_COPY = 50

        /** Rows looked at for one hand-off. Rows with nobody to go to must not hide the ones behind them. */
        private const val SELECTION_WINDOW = 200
    }

    private val spread = RelaySpread()

    fun calculatePriority(
        packetType: BleMeshPacketType,
        isOriginLocal: Boolean,
        statusCode: Int = 0
    ): Int {
        return when (packetType) {
            BleMeshPacketType.SOS -> if (isOriginLocal) PRIORITY_LOCAL_SOS else PRIORITY_RELAYED_SOS
            BleMeshPacketType.ACK -> PRIORITY_ACK
            BleMeshPacketType.STATUS -> if (isClosingCode(statusCode)) PRIORITY_CRITICAL_STATUS else 85
            BleMeshPacketType.INCIDENT_REPORT -> if (isOriginLocal) PRIORITY_LOCAL_REPORT else PRIORITY_RELAYED_REPORT
            BleMeshPacketType.ANNOUNCEMENT -> 110
        }
    }

    /**
     * BLE/GATT packets are always eligible immediately.
     *
     * The old advertisement transport persisted a future nextAdvertiseMs timestamp
     * and delayed retries by several seconds. GATT v4 does not use a queue-level
     * delay: if any eligible peer exists, the packet may be handed to it now.
     * RelaySpread decides when a neighbour that failed is tried again.
     */
    fun calculateNextAttemptDelay(
        @Suppress("UNUSED_PARAMETER") createdAtMs: Long,
        @Suppress("UNUSED_PARAMETER") attemptCount: Int
    ): Long = 0L

    suspend fun markAttempted(entity: RelayQueueEntity) {
        val now = System.currentTimeMillis()
        // Legacy Room column names are retained to avoid a database migration.
        // nextAdvertiseMs is deliberately kept at `now`, never in the future.
        relayDao.markAdvertised(entity.queueId, now, now)
        BleMeshLog.d(
            "RELAY_ATTEMPT_RECORDED",
            "queueId" to entity.queueId,
            "token" to BleMeshLog.token(entity.transportToken),
            "type" to entity.packetType,
            "count" to (entity.advertiseCount + 1),
            "nextDelayMs" to 0L
        )
    }

    /** [sourcePeerId] is the neighbour that sent the packet here, if it was not written on this phone. */
    suspend fun enqueueForRelay(
        packet: BleMeshPacket,
        payloadBytes: ByteArray,
        isOriginLocal: Boolean,
        sourcePeerId: String? = null
    ): Long {
        if (packet.hopCount > MAX_HOP) {
            BleMeshLog.w(
                "RELAY_ENQUEUE_HOP_REJECT",
                "token" to BleMeshLog.token(packet.transportTokenHex),
                "hop" to packet.hopCount,
                "maxHop" to MAX_HOP
            )
            return -1L
        }

        val isTerminal = relayDao.isTokenTerminal(packet.transportTokenHex)
        if (isTerminal && packet.packetType != BleMeshPacketType.STATUS) {
            BleMeshLog.d(
                "RELAY_ENQUEUE_TERMINAL_REJECT",
                "token" to BleMeshLog.token(packet.transportTokenHex),
                "type" to packet.packetType.name
            )
            return -1L
        }

        val queuePacketType = packet.queueIdentity()
        val now = System.currentTimeMillis()
        val priority = calculatePriority(packet.packetType, isOriginLocal, packet.statusCode)
        val ttlMs = when (packet.packetType) {
            BleMeshPacketType.ACK, BleMeshPacketType.STATUS -> ACK_STATUS_TTL_MS
            BleMeshPacketType.ANNOUNCEMENT -> 24 * 60 * 60_000L // 24 hours
            else -> SOS_REPORT_TTL_MS
        }

        // Mark locally-created packets as already seen so receiving the same token
        // back from another peer cannot create a relay loop.
        if (isOriginLocal) {
            relayDao.insertSeenPacket(
                SeenMeshPacketEntity(
                    transportToken = packet.transportTokenHex,
                    packetType = packet.seenIdentity(),
                    highestHop = packet.hopCount,
                    firstSeenMs = now,
                    lastSeenMs = now,
                    expiryMs = now + ttlMs,
                    deliveryState = "ORIGIN_LOCAL"
                )
            )
            // A phone that hears this message stops offering the SOS, and so must the one that sends it.
            if (packet.closesSos()) {
                relayDao.markTokenTerminal(
                    packet.transportTokenHex,
                    if (packet.statusCode == STATUS_CODE_RESOLVED) "RESOLVED" else "CANCELLED"
                )
                relayDao.removeTokenFromQueue(packet.transportTokenHex)
            }
        }
        if (sourcePeerId != null) spread.recordSource(packet.spreadKey(), sourcePeerId)

        // Other phones refuse a packet once it is this old, so it is not worth offering any longer.
        val expiryMs = MeshTimeSlot.createdAtMs(packet.creationTimeSlot, now) + packet.maxAgeMinutes() * 60_000L

        // Update existing queued work row with latest payload & timestamp if it already exists
        relayDao.getQueuedRelay(packet.transportTokenHex, queuePacketType, now)?.let { existing ->
            BleMeshLog.d(
                "RELAY_QUEUE_UPDATE_PAYLOAD",
                "queueId" to existing.queueId,
                "token" to BleMeshLog.token(packet.transportTokenHex),
                "type" to queuePacketType
            )
            val updated = existing.copy(
                payloadBytesHex = payloadBytes.toMeshHex(),
                isOriginLocal = isOriginLocal,
                hopCount = packet.hopCount,
                createdAtMs = now,
                expiryMs = expiryMs,
                nextAdvertiseMs = now,
                // The new packet has not been handed on yet, even if the one it replaces has.
                priority = priority,
                relayState = RelayQueueEntity.QUEUED
            )
            relayDao.enqueueRelay(updated)
            return existing.queueId
        }


        val entity = RelayQueueEntity(
            transportToken = packet.transportTokenHex,
            packetType = queuePacketType,
            payloadBytesHex = payloadBytes.toMeshHex(),
            priority = priority,
            isOriginLocal = isOriginLocal,
            hopCount = packet.hopCount,
            createdAtMs = now,
            expiryMs = expiryMs,
            lastAdvertiseMs = 0,
            nextAdvertiseMs = now,
            advertiseCount = 0,
            relayState = RelayQueueEntity.QUEUED
        )

        val rowId = relayDao.enqueueRelay(entity)
        BleMeshLog.i(
            "RELAY_ENQUEUED",
            "queueId" to rowId,
            "token" to BleMeshLog.token(packet.transportTokenHex),
            "type" to queuePacketType,
            "hop" to packet.hopCount,
            "originLocal" to isOriginLocal,
            "priority" to priority,
            "ttlMs" to (expiryMs - now)
        )

        return rowId
    }

    suspend fun getNextPacketToTransfer(): RelayQueueEntity? {
        return relayDao.getNextRelayPacket()
    }

    /**
     * Packets that a neighbour in range still needs, in the order to send them. A neighbour that
     * failed before is tried again only when nothing new is waiting, so one that keeps refusing
     * cannot hold up the rest. Further copies of replies and reports come last of all, so that they
     * cannot hold up an SOS. [excludedPeers] names those that must not be sent a packet at all.
     * [elapsedMs] comes from a clock that never jumps, because a phone's time is often corrected
     * when it gets a signal back.
     */
    internal suspend fun findWork(
        inRange: Set<String>,
        elapsedMs: Long,
        excludedPeers: suspend (RelayQueueEntity) -> Set<String>
    ): List<RelayWork> =
        relayDao.getNextRelayPackets(limit = SELECTION_WINDOW)
            .mapNotNull { queue ->
                val payload = queue.payloadBytesHex.meshHexToBytesOrNull()
                val packet = payload?.let(BleMeshPacketCodec::decode)
                if (payload == null || packet == null) {
                    BleMeshLog.e(
                        "GATT_RELAY_INVALID_PAYLOAD",
                        "queueId" to queue.queueId,
                        "token" to BleMeshLog.token(queue.transportToken)
                    )
                    removeQueueEntry(queue.queueId)
                    return@mapNotNull null
                }
                spread.nextTurn(packet.spreadKey(), inRange - excludedPeers(queue), elapsedMs)
                    ?.let { turn -> RelayWork(queue, payload, turn) }
            }
            .sortedWith(
                compareBy(
                    { it.queue.priority == PRIORITY_FURTHER_COPY },
                    { it.turn.isRetry },
                    { if (it.turn.isRetry) it.queue.lastAdvertiseMs else 0L }
                )
            )

    /**
     * The neighbour confirmed that it holds the packet. [neighboursReached] counts the different
     * ones that got it from this phone. It leaves the queue once that is enough.
     */
    internal suspend fun recordHandOff(
        queue: RelayQueueEntity,
        peerId: String,
        neighboursReached: Int,
        elapsedMs: Long
    ) {
        val packet = queue.decodedPacket()
        if (packet == null || neighboursReached >= packet.neighbourLimit()) {
            relayDao.removeDeliveredEntry(queue.queueId, queue.payloadBytesHex)
            return
        }
        spread.recordReached(packet.spreadKey(), peerId, elapsedMs)
        relayDao.keepSpreading(
            queueId = queue.queueId,
            deliveredPayloadHex = queue.payloadBytesHex,
            priority = if (packet.isReplyOrReport()) PRIORITY_FURTHER_COPY else queue.priority,
            now = System.currentTimeMillis()
        )
    }

    internal suspend fun recordFailedHandOff(queue: RelayQueueEntity, peerId: String, elapsedMs: Long) {
        queue.decodedPacket()?.let { spread.recordFailed(it.spreadKey(), peerId, elapsedMs) }
        markAttempted(queue)
    }

    // Compatibility aliases retained for older tests/callers while storage column
    // names are migrated separately. No emergency payload is advertised in v3.
    fun calculateNextAdvertiseDelay(createdAtMs: Long, advertiseCount: Int): Long =
        calculateNextAttemptDelay(createdAtMs, advertiseCount)

    suspend fun markAdvertised(entity: RelayQueueEntity) = markAttempted(entity)

    suspend fun getNextPacketToBroadcast(): RelayQueueEntity? = getNextPacketToTransfer()

    fun observeQueuedRelayCount(): Flow<Int> = relayDao.observeQueuedRelayCount()

    fun observeRelayWorkCount(): Flow<Int> = relayDao.observeRelayWorkCount()

    fun observeUndeliveredMessageCount(): Flow<Int> = relayDao.observeUndeliveredMessageCount()

    fun observeQueuedRelays(limit: Int): Flow<List<RelayQueueEntity>> =
        relayDao.observeQueuedRelays(limit.coerceIn(1, 2_000))

    suspend fun cleanupExpired() {
        val now = System.currentTimeMillis()
        relayDao.deleteExpiredRelayRows(now)
        relayDao.deleteExpiredSeenRows(now)
        val removedDuplicates = relayDao.deleteDuplicateQueuedRelays()
        if (removedDuplicates > 0) {
            BleMeshLog.w(
                "RELAY_DUPLICATES_CLEANED",
                "removed" to removedDuplicates
            )
        }
    }

    suspend fun makeRelayEligibleNow(queueId: Long) {
        relayDao.makeRelayEligibleNow(queueId)
        BleMeshLog.i("RELAY_MANUAL_RETRY", "queueId" to queueId)
    }

    suspend fun removeQueueEntry(queueId: Long) {
        relayDao.removeQueueEntry(queueId)
        BleMeshLog.w("RELAY_QUEUE_REMOVED", "queueId" to queueId)
    }

    suspend fun removeTokenFromQueue(token: String) {
        relayDao.removeTokenFromQueue(token)
        BleMeshLog.w("RELAY_TOKEN_REMOVED", "token" to BleMeshLog.token(token))
    }

    suspend fun clearAll() {
        relayDao.clearAllRelayQueue()
        BleMeshLog.w("RELAY_QUEUE_CLEARED_ALL")
    }
}


/** A packet that can be sent now, and the neighbours it may go to. */
internal class RelayWork(val queue: RelayQueueEntity, val payload: ByteArray, val turn: RelaySpread.Turn)

/**
 * What counts as "the same packet". An SOS is re-issued with a newer minute when the
 * person moves, so each minute is its own packet while the transport token stays fixed.
 */
internal fun BleMeshPacket.seenIdentity(): String {
    return when (packetType) {
        BleMeshPacketType.SOS -> "$SOS_IDENTITY_PREFIX$creationTimeSlot"
        BleMeshPacketType.ACK, BleMeshPacketType.STATUS, BleMeshPacketType.ANNOUNCEMENT -> "${packetType.name}:$statusCode"
        else -> packetType.name
    }
}

/** One queue row per SOS, so a newer position replaces one that is still waiting. */
internal fun BleMeshPacket.queueIdentity(): String =
    if (packetType == BleMeshPacketType.SOS) packetType.name else seenIdentity()

internal fun sosSlotFromIdentity(identity: String): Int? =
    identity.takeIf { it.startsWith(SOS_IDENTITY_PREFIX) }?.removePrefix(SOS_IDENTITY_PREFIX)?.toIntOrNull()

/** How many neighbours this phone hands the packet to. All but announcements go to everyone it meets. */
internal fun BleMeshPacket.neighbourLimit(): Int =
    if (packetType == BleMeshPacketType.ANNOUNCEMENT) ANNOUNCEMENT_NEIGHBOUR_LIMIT else Int.MAX_VALUE

internal fun BleMeshPacket.closesSos(): Boolean =
    packetType == BleMeshPacketType.STATUS && isClosingCode(statusCode)

/** Not the message that closes an SOS: that one has to catch up with every copy of the SOS. */
private fun BleMeshPacket.isReplyOrReport(): Boolean = when (packetType) {
    BleMeshPacketType.ACK, BleMeshPacketType.STATUS, BleMeshPacketType.INCIDENT_REPORT -> !closesSos()
    BleMeshPacketType.SOS, BleMeshPacketType.ANNOUNCEMENT -> false
}

/**
 * The packet type for a ready-made reply. The server lists "resolved" as an ACK, but phones do not
 * pass an ACK on once the SOS is closed, so it would stop at the first one.
 */
internal fun replyPacketType(messageType: String, statusCode: Int): BleMeshPacketType =
    if (messageType.equals("ACK", ignoreCase = true) && !isClosingCode(statusCode)) {
        BleMeshPacketType.ACK
    } else {
        BleMeshPacketType.STATUS
    }

private fun isClosingCode(statusCode: Int): Boolean =
    statusCode == STATUS_CODE_RESOLVED || statusCode == STATUS_CODE_CANCELLED

/** Phones refuse a packet older than this. A closing message lasts as long as the SOS copies it has to stop. */
internal fun BleMeshPacket.maxAgeMinutes(): Int = when (packetType) {
    BleMeshPacketType.ACK, BleMeshPacketType.STATUS -> if (closesSos()) 120 else 60
    else -> SOS_MAX_AGE_MINUTES
}

private const val SOS_MAX_AGE_MINUTES = 120

/**
 * Someone else's waiting SOS as a packet again. It keeps the minute in which it was created: with a newer
 * one, its old position would replace a later one on other phones. Only an SOS that they would refuse for
 * its age gets a new minute.
 */
internal fun PendingPacketEntity.toSosPacket(nowMs: Long = System.currentTimeMillis()): ByteArray {
    val created = MeshTimeSlot.current(timestamp)
    val hasPosition = latitude != 0.0 || longitude != 0.0
    return BleMeshPacketCodec.encodeEmergencyPacket(
        packetType = BleMeshPacketType.SOS,
        emergencyType = emergencyType,
        immediateDanger = true,
        subjectRelation = "SELF",
        hopCount = hopCount.coerceIn(0, BLE_MESH_MAX_HOPS),
        locationSource = if (hasPosition) LocationSource.GPS else LocationSource.UNKNOWN,
        transportToken = meshTokenOf(packetHash),
        latitude = latitude,
        longitude = longitude,
        horizontalAccuracyMeters = BleMeshPacketCodec.accuracyByte(gpsAccuracy.toFloat()),
        creationTimeSlot = if (MeshTimeSlot.isExpired(created, SOS_MAX_AGE_MINUTES, nowMs)) MeshTimeSlot.current(nowMs) else created,
        originDeviceId = originDeviceId
    )
}

/**
 * Includes the minute it was created, so that a newer position of an SOS goes to everyone again, and
 * so does a reply that is sent a second time.
 */
private fun BleMeshPacket.spreadKey(): String = "$transportTokenHex/${seenIdentity()}/$creationTimeSlot"

private fun RelayQueueEntity.decodedPacket(): BleMeshPacket? =
    payloadBytesHex.meshHexToBytesOrNull()?.let(BleMeshPacketCodec::decode)

private const val SOS_IDENTITY_PREFIX = "SOS:"
private const val STATUS_CODE_RESOLVED = 6
private const val STATUS_CODE_CANCELLED = 7
private const val ANNOUNCEMENT_NEIGHBOUR_LIMIT = 3
