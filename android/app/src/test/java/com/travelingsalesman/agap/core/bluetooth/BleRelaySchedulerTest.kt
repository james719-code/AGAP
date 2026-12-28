package com.travelingsalesman.agap.core.bluetooth

import com.travelingsalesman.agap.data.local.dao.RelayDao
import com.travelingsalesman.agap.data.local.entity.RelayQueueEntity
import com.travelingsalesman.agap.data.local.entity.SeenMeshPacketEntity
import com.travelingsalesman.agap.domain.model.LocationSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

open class FakeRelayDao(private val terminalToken: String? = null) : RelayDao {
    override suspend fun insertSeenPacket(seen: SeenMeshPacketEntity) = Unit

    override suspend fun getSeenPacket(token: String, packetType: String): SeenMeshPacketEntity? = null

    override suspend fun getSeenIdentities(token: String): List<String> = emptyList()

    override suspend fun removeDeliveredEntry(queueId: Long, deliveredPayloadHex: String) = Unit

    override suspend fun keepSpreading(queueId: Long, deliveredPayloadHex: String, priority: Int, now: Long) = Unit

    override suspend fun replacePayload(queueId: Long, oldPayloadHex: String, newPayloadHex: String) = Unit

    override suspend fun isTokenTerminal(token: String): Boolean = token == terminalToken

    override suspend fun enqueueRelay(packet: RelayQueueEntity): Long = 1L

    override suspend fun getQueuedRelay(
        token: String,
        packetType: String,
        now: Long
    ): RelayQueueEntity? = null

    override suspend fun getNextRelayPacket(now: Long): RelayQueueEntity? = null

    override suspend fun getNextRelayPackets(now: Long, limit: Int): List<RelayQueueEntity> = emptyList()

    override fun observeQueuedRelayCount(): Flow<Int> = flowOf(0)

    override fun observeRelayWorkCount(): Flow<Int> = flowOf(0)

    override fun observeUndeliveredMessageCount(now: Long): Flow<Int> = flowOf(0)

    override fun observeQueuedRelays(limit: Int): Flow<List<RelayQueueEntity>> = flowOf(emptyList())

    override suspend fun deleteDuplicateQueuedRelays(): Int = 0

    override suspend fun makeRelayEligibleNow(queueId: Long, now: Long) = Unit

    override suspend fun markAdvertised(queueId: Long, now: Long, nextAdvertiseMs: Long) = Unit

    override suspend fun removeQueueEntry(queueId: Long) = Unit

    override suspend fun clearAllRelayQueue() = Unit


    override suspend fun removeTokenFromQueue(token: String) = Unit

    override suspend fun removeUploadedFromQueue(token: String) = Unit

    override suspend fun deleteExpiredRelayRows(now: Long) = Unit

    override suspend fun deleteExpiredSeenRows(now: Long) = Unit

    override suspend fun markTokenTerminal(
        token: String,
        status: String,
        timeMs: Long,
        tombstoneExpiryMs: Long
    ) = Unit
}

/** Keeps rows like the real tables do, so that several phones can be simulated. */
internal class InMemoryRelayDao : FakeRelayDao() {
    private val seen = mutableMapOf<Pair<String, String>, SeenMeshPacketEntity>()
    private var lastQueueId = 0L
    val queue = linkedMapOf<Long, RelayQueueEntity>()
    val terminal = mutableSetOf<String>()

    override suspend fun insertSeenPacket(seen: SeenMeshPacketEntity) {
        this.seen[seen.transportToken to seen.packetType] = seen
    }

    override suspend fun getSeenPacket(token: String, packetType: String) = seen[token to packetType]

    override suspend fun getSeenIdentities(token: String) = seen.keys.filter { it.first == token }.map { it.second }

    override suspend fun isTokenTerminal(token: String) = token in terminal

    override suspend fun markTokenTerminal(token: String, status: String, timeMs: Long, tombstoneExpiryMs: Long) {
        terminal += token
    }

    override suspend fun getQueuedRelay(token: String, packetType: String, now: Long) =
        queue.values.firstOrNull { it.transportToken == token && it.packetType == packetType }

    override suspend fun getNextRelayPackets(now: Long, limit: Int): List<RelayQueueEntity> = queue.values
        .filter { it.expiryMs > now }
        .sortedWith(
            compareBy<RelayQueueEntity> { it.relayState != RelayQueueEntity.QUEUED }
                .thenByDescending { it.priority }
                .thenBy { it.lastAdvertiseMs }
                .thenBy { it.createdAtMs }
        )
        .take(limit)

    override suspend fun enqueueRelay(packet: RelayQueueEntity): Long {
        val id = packet.queueId.takeIf { it != 0L } ?: ++lastQueueId
        queue[id] = packet.copy(queueId = id)
        return id
    }

    override suspend fun markAdvertised(queueId: Long, now: Long, nextAdvertiseMs: Long) {
        queue.computeIfPresent(queueId) { _, row -> row.copy(lastAdvertiseMs = now) }
    }

    override suspend fun keepSpreading(queueId: Long, deliveredPayloadHex: String, priority: Int, now: Long) {
        queue.computeIfPresent(queueId) { _, row ->
            if (row.payloadBytesHex != deliveredPayloadHex) row
            else row.copy(relayState = RelayQueueEntity.SPREADING, priority = priority, lastAdvertiseMs = now)
        }
    }

    override suspend fun removeDeliveredEntry(queueId: Long, deliveredPayloadHex: String) {
        queue.values.removeAll { it.queueId == queueId && it.payloadBytesHex == deliveredPayloadHex }
    }

    override suspend fun removeTokenFromQueue(token: String) {
        queue.values.removeAll { it.transportToken == token }
    }
}

class BleRelaySchedulerTest {
    private val dao = InMemoryRelayDao()
    private val scheduler = BleRelayScheduler(dao)

    @Test
    fun handOff_keepsEveryPacketForTheOtherNeighbours() = runBlocking {
        queueSos()
        queueReply(BleMeshPacketType.ACK, statusCode = 2)
        queueReport("000000000001")

        handAllTo("a")

        val left = workFor("a", "b")
        assertEquals(setOf("SOS", "ACK:2", "INCIDENT_REPORT"), left.map { it.queue.packetType }.toSet())
        for (work in left) {
            assertEquals(RelayQueueEntity.SPREADING, work.queue.relayState)
            assertEquals(setOf("b"), work.turn.peerIds)
        }
    }

    @Test
    fun furtherCopiesOfAReply_neverHoldUpAnSos() = runBlocking {
        queueReply(BleMeshPacketType.ACK, statusCode = 2, from = "source")
        queueSos(from = "source")
        assertEquals("Nobody has either yet", listOf("ACK:2", "SOS"), workFor("a", "b").map { it.queue.packetType })

        handAllTo("a")
        val left = workFor("a", "b")
        assertEquals(listOf("SOS", "ACK:2"), left.map { it.queue.packetType })

        scheduler.recordFailedHandOff(left.first().queue, "b", elapsedMs = 0)
        assertEquals(
            "Not even when the SOS has to be tried again",
            listOf("SOS", "ACK:2"),
            workFor("a", "b", elapsedMs = 1_000).map { it.queue.packetType }
        )
    }

    @Test
    fun replySentASecondTime_goesToEveryNeighbourAgain() = runBlocking {
        queueReply(BleMeshPacketType.ACK, statusCode = 2, minutesAgo = 5)
        handAllTo("a")
        handAllTo("b")
        assertTrue(workFor("a", "b").isEmpty())

        queueReply(BleMeshPacketType.ACK, statusCode = 2)

        assertEquals(setOf("a", "b"), workFor("a", "b").single().turn.peerIds)
    }

    @Test
    fun handOff_removesAnAnnouncementAfterThreeNeighbours() = runBlocking {
        queue(
            BleMeshPacketCodec.encodeEmergencyPacket(
                packetType = BleMeshPacketType.ANNOUNCEMENT, emergencyType = "ANNOUNCEMENT", immediateDanger = false,
                subjectRelation = "SELF", hopCount = 0, locationSource = LocationSource.GPS,
                transportToken = SOS_TOKEN.meshHexToBytesOrNull()!!
            )
        )

        for (neighbour in 1..3) {
            val work = workFor("a", "b", "c", "d").single()
            scheduler.recordHandOff(work.queue, work.turn.peerIds.first(), neighbour, elapsedMs = 0)
        }

        assertTrue(dao.queue.isEmpty())
    }

    @Test
    fun newerPosition_goesToEveryNeighbourAgain() = runBlocking {
        queueSos(minutesAgo = 5)
        val older = workFor("a", "b").single()
        scheduler.recordHandOff(older.queue, "a", neighboursReached = 1, elapsedMs = 0)

        queueSos(minutesAgo = 1)
        // This transfer was still running when the newer position took its place.
        scheduler.recordHandOff(older.queue, "b", neighboursReached = 2, elapsedMs = 0)

        val newer = workFor("a", "b").single()
        assertEquals(RelayQueueEntity.QUEUED, newer.queue.relayState)
        assertEquals(setOf("a", "b"), newer.turn.peerIds)
    }

    @Test
    fun packetThatIsRefused_doesNotHoldUpAnother() = runBlocking {
        queueSos("000000000001")
        queueSos("000000000002")
        val refused = workFor("a").first()
        assertEquals("000000000001", refused.queue.transportToken)
        scheduler.recordFailedHandOff(refused.queue, "a", elapsedMs = 0)

        assertEquals(listOf("000000000002"), workFor("a").map { it.queue.transportToken })
        assertEquals(
            "Its turn comes again, but last",
            listOf("000000000002", "000000000001"),
            workFor("a", elapsedMs = 1_000).map { it.queue.transportToken }
        )
    }

    @Test
    fun neighbourThatFailed_isTriedAgainWhileTheSourceIsStillNear() = runBlocking {
        queueSos(from = "source")
        val work = workFor("source", "bridge").single()
        assertEquals(setOf("bridge"), work.turn.peerIds)
        scheduler.recordFailedHandOff(work.queue, "bridge", elapsedMs = 0)

        assertTrue(workFor("source", "bridge").isEmpty())
        val retry = workFor("source", "bridge", elapsedMs = 1_000).single()
        assertEquals(setOf("bridge"), retry.turn.peerIds)
    }

    @Test
    fun closingAnSosHere_stopsThisPhoneFromOfferingIt() = runBlocking {
        queueSos(minutesAgo = 3)
        queueReply(BleMeshPacketType.STATUS, statusCode = 6)
        queueSos(minutesAgo = 1)

        assertEquals("STATUS:6", dao.queue.values.single().packetType)
    }

    @Test
    fun closingReply_isAStatusEvenWhenTheServerListsItAsAnAck() {
        assertEquals(BleMeshPacketType.STATUS, replyPacketType("ACK", statusCode = 6))
        assertEquals(BleMeshPacketType.STATUS, replyPacketType("STATUS", statusCode = 7))
        assertEquals(BleMeshPacketType.ACK, replyPacketType("ACK", statusCode = 2))
        assertEquals(BleMeshPacketType.STATUS, replyPacketType("STATUS", statusCode = 4))
    }

    @Test
    fun packet_isNotKeptLongerThanOtherPhonesAcceptIt() = runBlocking {
        val now = System.currentTimeMillis()
        queueSos(minutesAgo = 90)
        assertEquals(30.0, minutesLeft(now), 1.5)

        dao.queue.clear()
        queueReply(BleMeshPacketType.STATUS, statusCode = 4)
        assertEquals(60.0, minutesLeft(now), 1.5)

        dao.queue.clear()
        queueReply(BleMeshPacketType.STATUS, statusCode = 6)
        assertEquals("As long as the SOS copies it has to stop", 120.0, minutesLeft(now), 1.5)
    }

    private fun minutesLeft(now: Long): Double = (dao.queue.values.single().expiryMs - now) / 60_000.0

    private suspend fun workFor(vararg inRange: String, elapsedMs: Long = 0): List<RelayWork> =
        scheduler.findWork(inRange.toSet(), elapsedMs) { emptySet() }

    /** [peer] takes everything that it still needs from this phone. */
    private suspend fun handAllTo(peer: String) = workFor(peer).forEach {
        scheduler.recordHandOff(it.queue, peer, neighboursReached = 1, elapsedMs = 0)
    }

    private suspend fun queueSos(token: String = SOS_TOKEN, minutesAgo: Int = 0, from: String? = null) = queue(
        BleMeshPacketCodec.encodeEmergencyPacket(
            packetType = BleMeshPacketType.SOS, emergencyType = "MEDICAL", immediateDanger = true,
            subjectRelation = "SELF", hopCount = 0, locationSource = LocationSource.GPS,
            transportToken = token.meshHexToBytesOrNull()!!, latitude = 13.14, longitude = 123.74,
            creationTimeSlot = slot(minutesAgo)
        ),
        from
    )

    private suspend fun queueReport(token: String) = queue(
        BleMeshPacketCodec.encodeEmergencyPacket(
            packetType = BleMeshPacketType.INCIDENT_REPORT, emergencyType = "FIRE", immediateDanger = false,
            subjectRelation = "OTHER_PERSON", hopCount = 0, locationSource = LocationSource.GPS,
            transportToken = token.meshHexToBytesOrNull()!!, latitude = 13.14, longitude = 123.74
        )
    )

    private suspend fun queueReply(
        type: BleMeshPacketType,
        statusCode: Int,
        minutesAgo: Int = 0,
        from: String? = null
    ) = queue(
        BleMeshPacketCodec.encodeResponsePacket(
            packetType = type, hopCount = 0, transportToken = SOS_TOKEN.meshHexToBytesOrNull()!!,
            statusCode = statusCode, creationTimeSlot = slot(minutesAgo)
        ),
        from
    )

    private fun slot(minutesAgo: Int): Int = MeshTimeSlot.current(System.currentTimeMillis() - minutesAgo * 60_000L)

    /** [from] is the neighbour that sent the packet here. Without one, it was written on this phone. */
    private suspend fun queue(payload: ByteArray, from: String? = null) {
        scheduler.enqueueForRelay(
            BleMeshPacketCodec.decode(payload)!!, payload, isOriginLocal = from == null, sourcePeerId = from
        )
    }

    @Test
    fun calculatePriority_returnsExpectedOrdering() {
        val scheduler = BleRelayScheduler(FakeRelayDao())

        val localSos = scheduler.calculatePriority(BleMeshPacketType.SOS, isOriginLocal = true)
        val ack = scheduler.calculatePriority(BleMeshPacketType.ACK, isOriginLocal = false)
        val criticalStatus = scheduler.calculatePriority(
            BleMeshPacketType.STATUS,
            isOriginLocal = false,
            statusCode = 6
        )
        val relayedSos = scheduler.calculatePriority(BleMeshPacketType.SOS, isOriginLocal = false)
        val localReport = scheduler.calculatePriority(
            BleMeshPacketType.INCIDENT_REPORT,
            isOriginLocal = true
        )

        assertEquals(100, localSos)
        assertEquals(95, ack)
        assertEquals(90, criticalStatus)
        assertEquals(80, relayedSos)
        assertEquals(70, localReport)
    }

    @Test
    fun enqueueForRelay_suppressesRelayIfTokenIsTerminal() = runBlocking {
        val fakeDao = FakeRelayDao(terminalToken = "abcdef123456")
        val scheduler = BleRelayScheduler(fakeDao)

        val packet = BleMeshPacket(
            protocolVersion = 2,
            packetType = BleMeshPacketType.SOS,
            emergencyType = "MEDICAL",
            transportToken = byteArrayOf(
                0xab.toByte(),
                0xcd.toByte(),
                0xef.toByte(),
                0x12.toByte(),
                0x34.toByte(),
                0x56.toByte()
            ),
            hopCount = 1
        )

        val result = scheduler.enqueueForRelay(packet, byteArrayOf(1, 2, 3), isOriginLocal = false)
        assertEquals(-1L, result)
    }

    @Test
    fun calculateNextAttemptDelay_isAlwaysZeroForGattRelay() {
        val scheduler = BleRelayScheduler(FakeRelayDao())
        val now = System.currentTimeMillis()

        assertEquals(0L, scheduler.calculateNextAttemptDelay(now - 1_000L, 1))
        assertEquals(0L, scheduler.calculateNextAttemptDelay(now - 40 * 60 * 1_000L, 99))
    }

    private companion object {
        const val SOS_TOKEN = "a73c91f2084d"
    }
}
