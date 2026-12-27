package com.travelingsalesman.agap.core.bluetooth

import com.travelingsalesman.agap.data.local.dao.RelayDao
import com.travelingsalesman.agap.domain.model.LocationSource
import javax.inject.Inject

/**
 * Moves an active SOS over the mesh by re-issuing the original SOS packet with the same
 * transport token and emergency type, but a newer minute and position. Receivers update
 * the incident they already have; a phone that missed the first packet still gets a
 * complete SOS, and older app versions simply ignore the repeat.
 */
class SosLocationRelay @Inject constructor(
    private val relayScheduler: BleRelayScheduler,
    private val relayDao: RelayDao
) {
    /**
     * Queues at most one update per minute, the resolution of the packet's time field.
     * Returns false when this minute is already used, by an update or by the SOS itself:
     * other phones would drop a second packet, so the caller should retry next minute.
     * Without a position the SOS is repeated as [LocationSource.UNKNOWN].
     */
    suspend fun send(
        transportTokenHex: String,
        emergencyType: String,
        originDeviceId: String?,
        latitude: Double?,
        longitude: Double?,
        accuracyMeters: Float?,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val token = transportTokenHex.meshHexToBytesOrNull()?.takeIf { it.size == TOKEN_BYTES } ?: return false
        val slot = MeshTimeSlot.current(nowMs)
        val hasPosition = latitude != null && longitude != null

        val payload = BleMeshPacketCodec.encodeEmergencyPacket(
            packetType = BleMeshPacketType.SOS,
            emergencyType = emergencyType,
            immediateDanger = true,
            subjectRelation = "SELF",
            hopCount = 0,
            locationSource = if (hasPosition) LocationSource.GPS else LocationSource.UNKNOWN,
            transportToken = token,
            latitude = latitude.takeIf { hasPosition } ?: 0.0,
            longitude = longitude.takeIf { hasPosition } ?: 0.0,
            horizontalAccuracyMeters = BleMeshPacketCodec.accuracyByte(accuracyMeters.takeIf { hasPosition }),
            creationTimeSlot = slot,
            originDeviceId = originDeviceId
        )
        val packet = BleMeshPacketCodec.decode(payload) ?: return false
        if (relayDao.getSeenPacket(packet.transportTokenHex, packet.seenIdentity()) != null) return false
        return relayScheduler.enqueueForRelay(packet, payload, isOriginLocal = true) >= 0
    }

    companion object {
        private const val TOKEN_BYTES = 6

        /** Well inside the 2-hour packet life, so a relay phone arriving later still hears it. */
        const val RESEND_INTERVAL_MS = 30 * 60_000L

        /** An SOS is kept alive this long after it was raised, unless it is closed sooner. */
        const val RESEND_WINDOW_MS = 72 * 60 * 60_000L

        /**
         * True when an SOS from someone who is not moving should be sent again. A negative
         * [sinceSentMs] means the phone's clock was set back, so do not wait for it to catch up.
         */
        internal fun isResendDue(sinceSentMs: Long, sosAgeMs: Long): Boolean =
            sinceSentMs !in 0 until RESEND_INTERVAL_MS && sosAgeMs <= RESEND_WINDOW_MS
    }
}
