package com.travelingsalesman.agap.core.bluetooth

import android.content.ContextWrapper
import com.travelingsalesman.agap.core.notification.AdminAlertNotificationCoordinator
import com.travelingsalesman.agap.core.notification.EmergencyNotificationCoordinator
import com.travelingsalesman.agap.data.local.dao.PendingPacketDao
import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.MeshDeliveryEventEntity
import com.travelingsalesman.agap.data.local.entity.PendingPacketEntity
import com.travelingsalesman.agap.data.local.entity.RelayQueueEntity
import com.travelingsalesman.agap.domain.model.LocationSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** What a responder's phone keeps and passes on when it receives an SOS. */
class BlePacketProcessorTest {
    private val uploads = linkedMapOf<String, PendingPacketEntity>()
    private val incidents = mutableListOf<IncidentEntity>()
    private val history = mutableListOf<MeshDeliveryEventEntity>()
    private val relayed = mutableListOf<String>()
    private val alerts = mutableListOf<AdminAlertEntity>()

    @Test
    fun `SOS from outside the world is kept and relayed without a position`() = runBlocking {
        receive(sos(latitude = 200.0))

        val upload = uploads.values.single()
        assertEquals("MEDICAL", upload.emergencyType)
        assertEquals(listOf(0.0, 0.0, 0.0), listOf(upload.latitude, upload.longitude, upload.gpsAccuracy))
        val incident = incidents.single()
        assertEquals("MEDICAL", incident.emergencyType)
        assertEquals(listOf(0.0, 0.0, 0.0), listOf(incident.latitude, incident.longitude, incident.gpsAccuracy))
        assertTrue(history.all { it.latitude == 0.0 && it.longitude == 0.0 })

        val passedOn = relayed.single()
        assertEquals("Bytes 8 to 15 hold the position", "0".repeat(16), passedOn.substring(16, 32))
        val packet = decode(passedOn)
        assertEquals("MEDICAL", packet.emergencyType)
        assertEquals(LocationSource.UNKNOWN, packet.locationSource)
        assertEquals(1, packet.hopCount)
    }

    @Test
    fun `SOS of an unknown type is kept, shown and relayed`() = runBlocking {
        receive(sos(type = "UNKNOWN"))

        assertEquals("UNKNOWN", uploads.values.single().emergencyType)
        assertEquals("UNKNOWN", incidents.single().emergencyType)
        assertEquals("UNKNOWN", decode(relayed.single()).emergencyType)
    }

    @Test
    fun `refused SOS gets its place in the queue back when its position changes`() = runBlocking {
        receive(sos())
        uploads.replaceAll { _, upload -> upload.copy(priority = -2) }

        receive(sos(latitude = 200.0, minutesLater = 1))
        assertTrue("There is nothing new to send yet", uploads.values.single().isRefused)

        receive(sos(latitude = 13.15, minutesLater = 2))
        assertFalse(uploads.values.single().isRefused)
        assertEquals(13.15, uploads.values.single().latitude, 1e-6)
    }

    @Test
    fun `announcement of an alert that this phone already has adds no second one`() = runBlocking {
        receive(announcement("uuid-from-the-server"))
        assertEquals(meshTokenOf("uuid-from-the-server").toMeshHex(), alerts.single().uuid)
        assertTrue(alerts.single().isPlaceholder)

        alerts += alerts.single().copy(id = 41L, uuid = "another-from-the-server", isPlaceholder = false)
        receive(announcement("another-from-the-server"))
        assertEquals(2, alerts.size)
    }

    private val start = System.currentTimeMillis() - 10 * 60_000L

    private fun announcement(uuid: String): ByteArray = BleMeshPacketCodec.encodeEmergencyPacket(
        packetType = BleMeshPacketType.ANNOUNCEMENT,
        emergencyType = "ANNOUNCEMENT",
        immediateDanger = true,
        subjectRelation = "SELF",
        hopCount = 0,
        locationSource = LocationSource.UNKNOWN,
        transportToken = meshTokenOf(uuid),
        severityCode = 2
    )

    private fun sos(type: String = "MEDICAL", latitude: Double = 13.14, minutesLater: Int = 0): ByteArray =
        BleMeshPacketCodec.encodeEmergencyPacket(
            packetType = BleMeshPacketType.SOS,
            emergencyType = type,
            immediateDanger = true,
            subjectRelation = "SELF",
            hopCount = 0,
            locationSource = LocationSource.GPS,
            transportToken = byteArrayOf(1, 2, 3, 4, 5, 6),
            latitude = latitude,
            longitude = 123.74,
            horizontalAccuracyMeters = 5,
            creationTimeSlot = MeshTimeSlot.current(start + minutesLater * 60_000L),
            originDeviceId = "device-7"
        )

    private fun decode(payloadHex: String): BleMeshPacket =
        requireNotNull(BleMeshPacketCodec.decode(payloadHex.meshHexToBytesOrNull()!!))

    private suspend fun receive(payload: ByteArray) {
        requireNotNull(processor.processIncomingPacket(payload, UserRole.RESPONDER))
    }

    private val relayDao = object : FakeRelayDao() {
        override suspend fun enqueueRelay(packet: RelayQueueEntity): Long = 1L.also { relayed += packet.payloadBytesHex }
    }

    private val processor = BlePacketProcessor(
        relayDao = relayDao,
        incidentDao = fake { name, args ->
            when (name) {
                "getIncidentByPacketHash" -> incidents.lastOrNull()
                "addIncident" -> Unit.also { incidents += args[0] as IncidentEntity }
                else -> error("Unexpected IncidentDao.$name")
            }
        },
        adminAlertDao = fake { name, args ->
            when (name) {
                "getUuids" -> alerts.map { it.uuid }
                "insertAlerts" -> Unit.also { alerts += (args[0] as List<*>).map { it as AdminAlertEntity } }
                else -> error("Unexpected AdminAlertDao.$name")
            }
        },
        reportDao = fake { _, _ -> null },
        pendingPacketDao = fake<PendingPacketDao> { name, args ->
            when (name) {
                "getPacketByHash" -> uploads[args[0]]
                "insertPacket" -> Unit.also { (args[0] as PendingPacketEntity).let { uploads[it.packetHash] = it } }
                else -> error("Unexpected PendingPacketDao.$name")
            }
        },
        meshDeliveryEventDao = fake { _, args -> Unit.also { history += args[0] as MeshDeliveryEventEntity } },
        messageDao = fake { name, _ -> error("Unexpected MessageDao.$name") },
        predefinedMessageDao = fake { name, _ -> error("Unexpected PredefinedMessageDao.$name") },
        relayScheduler = BleRelayScheduler(relayDao),
        visibilityPolicy = BleVisibilityPolicy(),
        emergencyNotifications = EmergencyNotificationCoordinator(ContextWrapper(null), fake { _, _ -> emptyList<String>() }),
        adminAlertNotifications = AdminAlertNotificationCoordinator(ContextWrapper(null))
    )

    private companion object {
        /** Suspend functions work here because each fake answers without suspending. */
        inline fun <reified T> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
                answer(method.name, args ?: emptyArray())
            } as T
    }
}
