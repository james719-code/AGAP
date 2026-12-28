package com.travelingsalesman.agap.core.bluetooth

import android.content.Context
import android.content.ContextWrapper
import com.travelingsalesman.agap.core.notification.AdminAlertNotificationCoordinator
import com.travelingsalesman.agap.core.notification.EmergencyNotificationCoordinator
import com.travelingsalesman.agap.data.local.dao.IncidentDao
import com.travelingsalesman.agap.data.local.dao.PendingPacketDao
import com.travelingsalesman.agap.data.local.dao.RelayDao
import com.travelingsalesman.agap.data.local.entity.IncidentMessageEntity
import com.travelingsalesman.agap.data.local.entity.LocalIncidentReportEntity
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.PendingPacketEntity
import com.travelingsalesman.agap.domain.model.LocationSource
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Passes real packets between simulated phones: sender -> relay -> responder. */
class SosLocationRelayTest {
    private val start = System.currentTimeMillis() - 30 * MINUTE

    @Test
    fun `responder two hops away sees one incident move`() = runBlocking {
        val sender = Phone()
        val relay = Phone()
        val responder = Phone(UserRole.RESPONDER)

        sender.raiseSos(start)
        relay.receive(sender.outgoing())
        responder.receive(relay.outgoing())
        assertEquals(LAT, responder.incidents.values.single().latitude, 1e-6)

        assertTrue(sender.move(LAT + 0.01, start + 3 * MINUTE))
        relay.receive(sender.outgoing())
        responder.receive(relay.outgoing())

        val incident = responder.incidents.values.single()
        assertEquals(LAT + 0.01, incident.latitude, 1e-6)
        assertEquals(12.0, incident.gpsAccuracy, 0.0)
        assertEquals("MEDICAL", incident.emergencyType)
        assertTrue("A relaying citizen must not see the incident", relay.incidents.isEmpty())
    }

    @Test
    fun `sender queues one packet per minute and none in the minute of the SOS`() = runBlocking {
        val sender = Phone()
        sender.raiseSos(start)

        assertFalse(sender.move(LAT + 0.001, start))
        assertTrue(sender.move(LAT + 0.002, start + MINUTE))
        assertFalse(sender.move(LAT + 0.003, start + MINUTE))
        assertTrue(sender.move(LAT + 0.004, start + 2 * MINUTE))
        assertEquals("A newer position replaces the waiting one", 1, sender.relayDao.queue.size)
        assertEquals(LAT + 0.004, BleMeshPacketCodec.decode(sender.outgoing())!!.latitude, 1e-6)
    }

    @Test
    fun `offering a waiting SOS again does not make its old position look new`() {
        val now = start + 20 * MINUTE
        val waiting = PendingPacketEntity(
            packetHash = "a73c91f2084d", targetId = "BLE", emergencyType = "FIRE", latitude = LAT, longitude = 123.74,
            gpsAccuracy = 12.0, timestamp = start, hopCount = 2, encryptedPayload = ""
        )

        val again = BleMeshPacketCodec.decode(waiting.toSosPacket(now))!!
        assertEquals("a73c91f2084d", again.transportTokenHex)
        assertEquals("FIRE", again.emergencyType)
        assertEquals(MeshTimeSlot.current(start), again.creationTimeSlot)
        assertEquals(LAT, again.latitude, 1e-6)
        assertEquals(12, again.horizontalAccuracyMeters)
        assertEquals(2, again.hopCount)

        val withoutPosition = BleMeshPacketCodec.decode(waiting.copy(latitude = 0.0, longitude = 0.0).toSosPacket(now))!!
        assertEquals(LocationSource.UNKNOWN, withoutPosition.locationSource)

        // Other phones refuse it after two hours. A new minute is then the only way to pass it on.
        val muchLater = start + 180 * MINUTE
        assertEquals(MeshTimeSlot.current(muchLater), BleMeshPacketCodec.decode(waiting.toSosPacket(muchLater))!!.creationTimeSlot)
    }

    @Test
    fun `late older position does not move the incident back or get relayed`() = runBlocking {
        val sender = Phone()
        val responder = Phone(UserRole.RESPONDER)
        sender.raiseSos(start)
        val original = sender.outgoing()
        sender.move(LAT + 0.01, start + 2 * MINUTE)
        val older = sender.outgoing()
        sender.move(LAT + 0.02, start + 5 * MINUTE)

        responder.receive(sender.outgoing())
        val queued = responder.outgoing().toList()
        assertNull(responder.receive(older))
        assertNull(responder.receive(original))

        assertEquals(LAT + 0.02, responder.incidents.values.single().latitude, 1e-6)
        assertEquals(queued, responder.outgoing().toList())
        assertNotNull(
            "The sender needs an acknowledgement for a superseded packet",
            responder.relayDao.getSeenPacket(TOKEN, BleMeshPacketCodec.decode(older)!!.seenIdentity())
        )
    }

    @Test
    fun `phone that missed the first packet still gets a complete SOS`() = runBlocking {
        val sender = Phone()
        val responder = Phone(UserRole.RESPONDER)
        sender.raiseSos(start)
        sender.move(LAT + 0.01, start + MINUTE)

        responder.receive(sender.outgoing())

        assertEquals("MEDICAL", responder.incidents.values.single().emergencyType)
    }

    @Test
    fun `closed SOS is not reopened or relayed by a later position`() = runBlocking {
        val sender = Phone()
        val responder = Phone(UserRole.RESPONDER)
        sender.raiseSos(start)
        responder.receive(sender.outgoing())
        responder.relayDao.terminal += TOKEN
        responder.relayDao.queue.clear()

        sender.move(LAT + 0.01, start + MINUTE)
        assertNull(responder.receive(sender.outgoing()))

        assertEquals(LAT, responder.incidents.values.single().latitude, 1e-6)
        assertTrue(responder.relayDao.queue.isEmpty())
        sender.relayDao.terminal += TOKEN
        assertFalse(sender.move(LAT + 0.02, start + 2 * MINUTE))
    }

    @Test
    fun `SOS without a position is shown and gets its position later`() = runBlocking {
        val sender = Phone()
        val responder = Phone(UserRole.RESPONDER)
        assertTrue(sender.move(null, start))
        responder.receive(sender.outgoing())
        assertEquals(0.0, responder.incidents.values.single().latitude, 0.0)

        assertTrue(sender.move(LAT, start + MINUTE))
        responder.receive(sender.outgoing())

        assertEquals(LAT, responder.incidents.values.single().latitude, 1e-6)
        assertEquals(LAT, responder.pending.values.single().latitude, 1e-6)
    }

    @Test
    fun `unknown position never replaces a known one`() = runBlocking {
        val responder = Phone(UserRole.RESPONDER)
        responder.receive(sos(start, LAT, LocationSource.GPS))
        responder.receive(sos(start + MINUTE, 0.0, LocationSource.UNKNOWN))

        assertEquals(LAT, responder.incidents.values.single().latitude, 1e-6)
        assertEquals(LAT, responder.pending.values.single().latitude, 1e-6)
    }

    @Test
    fun `gateway keeps one waiting upload with the newest position and the first arrival time`() = runBlocking {
        val sender = Phone()
        val gateway = Phone()
        sender.raiseSos(start)
        gateway.receive(sender.outgoing())
        val first = gateway.pending.values.single()
        sender.move(LAT + 0.01, start + 4 * MINUTE)
        gateway.receive(sender.outgoing())

        val waiting = gateway.pending.values.single()
        assertEquals(LAT + 0.01, waiting.latitude, 1e-6)
        assertEquals(first.createdAt, waiting.createdAt)
        assertEquals(4 * MINUTE, waiting.timestamp - first.timestamp)
        assertEquals(DEVICE, waiting.originDeviceId)
    }

    @Test
    fun `still person is heard by a phone that arrives after the first packet expired`() = runBlocking {
        val now = System.currentTimeMillis()
        val raisedAt = now - 5 * 60 * MINUTE
        val sender = Phone()
        val responder = Phone(UserRole.RESPONDER)
        sender.raiseSos(raisedAt)
        assertNull("The first packet is too old by now", responder.receive(sender.outgoing()))

        assertTrue(sender.move(LAT, now))
        responder.receive(sender.outgoing())

        assertEquals(LAT, responder.incidents.values.single().latitude, 1e-6)
        assertEquals(1, sender.relayDao.queue.size)
    }

    @Test
    fun `SOS is repeated every half hour for three days`() {
        val interval = SosLocationRelay.RESEND_INTERVAL_MS
        val window = SosLocationRelay.RESEND_WINDOW_MS

        assertFalse(SosLocationRelay.isResendDue(sinceSentMs = interval - 1, sosAgeMs = interval))
        assertTrue(SosLocationRelay.isResendDue(sinceSentMs = interval, sosAgeMs = interval))
        assertTrue(SosLocationRelay.isResendDue(sinceSentMs = interval, sosAgeMs = window))
        assertFalse(SosLocationRelay.isResendDue(sinceSentMs = interval, sosAgeMs = window + 1))
        assertTrue("Clock set back", SosLocationRelay.isResendDue(sinceSentMs = -1, sosAgeMs = interval))
        assertTrue("A repeat must come before the packet expires", interval < BleRelayScheduler.SOS_REPORT_TTL_MS)
        assertTrue("A closed SOS must stay closed while repeats can arrive", window < RelayDao.CLOSED_SOS_MEMORY_MS)
    }

    @Test
    fun `re-issued SOS matches the published test vector`() {
        val first = BleMeshPacketCodec.decode("8300a73c91f2084d07d4df0249c1d0670503e86d76".meshHexToBytesOrNull()!!)!!
        val moved = BleMeshPacketCodec.decode("8300a73c91f2084d07d50a6949c1fbce0c03ebcec5".meshHexToBytesOrNull()!!)!!

        assertEquals(first.transportTokenHex, moved.transportTokenHex)
        assertEquals(first.queueIdentity(), moved.queueIdentity())
        assertEquals("SOS:1003", moved.seenIdentity())
        assertEquals(13.1402345, moved.latitude, 1e-7)
        assertEquals(12, moved.horizontalAccuracyMeters)
        assertTrue(MeshTimeSlot.isNewer(moved.creationTimeSlot, than = first.creationTimeSlot))
    }

    @Test
    fun `reply to an SOS sent offline is kept on the phone that sent it`() = runBlocking {
        val sender = Phone()
        sender.ownReports[TOKEN] = ownReport()

        sender.receive(reply())

        val incident = sender.incidents.values.single()
        assertEquals("MEDICAL", incident.emergencyType)
        assertEquals(LAT, incident.latitude, 1e-6)
        assertEquals(TOKEN, incident.logicalId)
        assertEquals(incident.incidentId, sender.messages.single().incidentId)
        assertEquals("RECEIVED", sender.messages.single().deliveryState)
    }

    @Test
    fun `reply to someone else's unknown SOS adds nothing`() = runBlocking {
        val bystander = Phone()

        bystander.receive(reply())

        assertTrue(bystander.incidents.isEmpty())
        assertTrue(bystander.messages.isEmpty())
    }

    @Test
    fun `SOS gets out of a group of linked phones to a bridge beside it`() = runBlocking {
        val group = linkedGroup()
        val bridge = phoneBeside(group.last(), id = "bridge", role = UserRole.RESPONDER)

        group.first().raiseSos(start)
        relayUntilQuiet(group + bridge)

        assertEquals(LAT, bridge.incidents.values.single().latitude, 1e-6)
    }

    @Test
    fun `reply gets out of a group of linked phones to the person beside it`() = runBlocking {
        val group = linkedGroup()
        val sender = phoneBeside(group.last(), id = "sender")
        sender.ownReports[TOKEN] = ownReport()
        sender.raiseSos(start)
        relayUntilQuiet(group + sender)

        group.first().sendReply(BleMeshPacketType.ACK, statusCode = 2)
        relayUntilQuiet(group + sender)

        assertEquals(2, sender.messages.single().protocolCode)
    }

    @Test
    fun `waiting reply still goes to a person who has sent the SOS again`() = runBlocking {
        val sender = Phone(id = "sender")
        val relay = phoneBeside(sender, id = "relay")
        sender.ownReports[TOKEN] = ownReport()
        sender.raiseSos(start)
        relay.receive(sender.outgoing(), from = "sender")
        relay.receive(reply(), from = "responder")

        sender.move(LAT + 0.01, start + 5 * MINUTE)
        relay.receive(sender.outgoing(), from = "sender")
        relayUntilQuiet(listOf(sender, relay))

        assertEquals(2, sender.messages.single().protocolCode)
    }

    @Test
    fun `closing an SOS stops every copy of it`() = runBlocking {
        val group = linkedGroup()
        val bridge = phoneBeside(group.last(), id = "bridge", role = UserRole.RESPONDER)
        group.first().raiseSos(start)
        relayUntilQuiet(group + bridge)

        bridge.sendReply(BleMeshPacketType.STATUS, statusCode = 6)
        relayUntilQuiet(group + bridge)

        for (phone in group + bridge) {
            assertTrue("${phone.id} knows that it is closed", TOKEN in phone.relayDao.terminal)
            assertTrue("${phone.id} no longer offers it", phone.relayDao.queue.values.none { it.packetType == "SOS" })
        }
    }

    /** Four phones that are all connected to each other through Nearby. */
    private fun linkedGroup(): List<Phone> {
        val group = listOf("a", "b", "c", "d").map { Phone(id = it) }
        group.forEach { phone -> phone.linked += group - phone }
        return group
    }

    /** Only [neighbour] can hear it, and only over plain Bluetooth. */
    private fun phoneBeside(neighbour: Phone, id: String, role: UserRole = UserRole.CITIZEN): Phone {
        val phone = Phone(role, id)
        phone.overBluetooth += neighbour
        neighbour.overBluetooth += phone
        return phone
    }

    /** The phones take turns, one hand-off each, until none of them has anything left to hand on. */
    private suspend fun relayUntilQuiet(phones: List<Phone>) {
        do {
            elapsedMs += 1_000
            val handOffs = phones.count { it.handOff(elapsedMs) }
        } while (handOffs > 0)
    }

    private var elapsedMs = 0L

    /** What the phone of the person in need keeps about their SOS. */
    private fun ownReport() = LocalIncidentReportEntity(
        reportUuid = "report-1",
        transportToken = TOKEN,
        incidentUuid = null,
        emergencyType = "MEDICAL",
        latitude = LAT,
        longitude = LON
    )

    private class Phone(private val role: UserRole = UserRole.CITIZEN, val id: String = "") {
        /** Phones in range. Those linked through Nearby go first, as in the app. */
        val linked = mutableListOf<Phone>()
        val overBluetooth = mutableListOf<Phone>()

        val ownReports = mutableMapOf<String, LocalIncidentReportEntity>()
        val messages = mutableListOf<IncidentMessageEntity>()
        val relayDao = InMemoryRelayDao()
        val incidents = linkedMapOf<String, IncidentEntity>()
        val pending = linkedMapOf<String, PendingPacketEntity>()
        private val scheduler = BleRelayScheduler(relayDao)
        private val locationRelay = SosLocationRelay(scheduler, relayDao)
        private val context = unusedContext()

        private val processor = BlePacketProcessor(
            relayDao = relayDao,
            incidentDao = fake<IncidentDao> { name, args ->
                when (name) {
                    "getIncidentByPacketHash" -> incidents[args[0]]
                    "updateIncidentStatus" -> Unit
                    "addIncident" -> Unit.also { (args[0] as IncidentEntity).let { incidents[it.packetHash] = it } }
                    else -> error("Unexpected IncidentDao.$name")
                }
            },
            adminAlertDao = fake { _, _ -> null },
            reportDao = fake { name, args -> if (name == "getReportByToken") ownReports[args[0]] else null },
            pendingPacketDao = fake<PendingPacketDao> { name, args ->
                when (name) {
                    "getPacketByHash" -> pending[args[0]]
                    "insertPacket" -> Unit.also { (args[0] as PendingPacketEntity).let { pending[it.packetHash] = it } }
                    else -> error("Unexpected PendingPacketDao.$name")
                }
            },
            meshDeliveryEventDao = fake { _, _ -> Unit },
            messageDao = fake { name, args ->
                if (name == "insertMessage") Unit.also { messages += args[0] as IncidentMessageEntity } else null
            },
            predefinedMessageDao = fake { _, _ -> null },
            relayScheduler = scheduler,
            visibilityPolicy = BleVisibilityPolicy(),
            emergencyNotifications = EmergencyNotificationCoordinator(context, fake { _, _ -> emptyList<String>() }),
            adminAlertNotifications = AdminAlertNotificationCoordinator(context)
        )

        suspend fun raiseSos(atMs: Long) {
            val payload = sos(atMs, LAT, LocationSource.GPS)
            scheduler.enqueueForRelay(BleMeshPacketCodec.decode(payload)!!, payload, isOriginLocal = true)
        }

        suspend fun move(latitude: Double?, atMs: Long): Boolean = locationRelay.send(
            transportTokenHex = TOKEN,
            emergencyType = "MEDICAL",
            originDeviceId = DEVICE,
            latitude = latitude,
            longitude = LON.takeIf { latitude != null },
            accuracyMeters = 12f,
            nowMs = atMs
        )

        suspend fun receive(payload: ByteArray, from: String? = null): BleMeshPacket? =
            processor.processIncomingPacket(payload, role, sourcePeerId = from)

        fun outgoing(): ByteArray = relayDao.queue.values.single().payloadBytesHex.meshHexToBytesOrNull()!!

        suspend fun sendReply(type: BleMeshPacketType, statusCode: Int) {
            val payload = reply(type, statusCode)
            scheduler.enqueueForRelay(BleMeshPacketCodec.decode(payload)!!, payload, isOriginLocal = true)
        }

        /** Hands one packet to one phone in range. False when nobody needs anything from this phone. */
        suspend fun handOff(elapsedMs: Long): Boolean {
            val inRange = linked + overBluetooth
            val work = scheduler.findWork(inRange.map { it.id }.toSet(), elapsedMs) { emptySet() }.firstOrNull()
                ?: return false
            val peer = inRange.first { it.id in work.turn.peerIds }
            if (peer.confirms(work.payload, from = id)) {
                scheduler.recordHandOff(work.queue, peer.id, neighboursReached = 1, elapsedMs = elapsedMs)
            } else {
                scheduler.recordFailedHandOff(work.queue, peer.id, elapsedMs)
            }
            return true
        }

        /** Like the real receiver, confirms a packet that it saves and one that it already holds. */
        private suspend fun confirms(payload: ByteArray, from: String): Boolean {
            val packet = BleMeshPacketCodec.decode(payload)!!
            receive(payload, from)
            return relayDao.getSeenPacket(packet.transportTokenHex, packet.seenIdentity()) != null
        }
    }

    private companion object {
        const val MINUTE = 60_000L
        const val TOKEN = "a73c91f2084d"
        const val DEVICE = "DEV-ANDROID-0123456789abcdef"
        const val LAT = 13.14
        const val LON = 123.74

        fun sos(atMs: Long, latitude: Double, source: LocationSource): ByteArray = BleMeshPacketCodec.encodeEmergencyPacket(
            packetType = BleMeshPacketType.SOS,
            emergencyType = "MEDICAL",
            immediateDanger = true,
            subjectRelation = "SELF",
            hopCount = 0,
            locationSource = source,
            transportToken = TOKEN.meshHexToBytesOrNull()!!,
            latitude = latitude,
            longitude = if (latitude == 0.0) 0.0 else LON,
            horizontalAccuracyMeters = 5,
            creationTimeSlot = MeshTimeSlot.current(atMs),
            originDeviceId = DEVICE
        )

        fun reply(type: BleMeshPacketType = BleMeshPacketType.ACK, statusCode: Int = 2): ByteArray =
            BleMeshPacketCodec.encodeResponsePacket(
                packetType = type,
                hopCount = 0,
                transportToken = TOKEN.meshHexToBytesOrNull()!!,
                statusCode = statusCode
            )

        /** Suspend functions work here because each fake answers without suspending. */
        inline fun <reified T> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
                answer(method.name, args ?: emptyArray())
            } as T

        /** The notification coordinators only store the context until a notification is posted. */
        fun unusedContext(): Context {
            val unsafeClass = Class.forName("sun.misc.Unsafe")
            val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            return unsafeClass.getMethod("allocateInstance", Class::class.java)
                .invoke(unsafe, ContextWrapper::class.java) as Context
        }
    }
}
