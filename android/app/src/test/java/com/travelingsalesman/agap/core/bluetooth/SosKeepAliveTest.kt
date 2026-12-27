package com.travelingsalesman.agap.core.bluetooth

import android.content.SharedPreferences
import com.travelingsalesman.agap.data.local.dao.ReportDao
import com.travelingsalesman.agap.data.local.entity.LocalIncidentReportEntity
import com.travelingsalesman.agap.data.local.entity.RelayQueueEntity
import com.travelingsalesman.agap.domain.model.LocationSource
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SosKeepAliveTest {
    private val raisedAt = 1_800_000_000_000L
    private val disk = mutableMapOf<String, Any?>()
    private val queued = mutableListOf<BleMeshPacket>()
    private var closed = false
    private var report = LocalIncidentReportEntity(
        reportUuid = "report", transportToken = TOKEN, incidentUuid = null, submissionType = "QUICK_SOS",
        latitude = 13.14, longitude = 123.74, gpsAccuracyMeters = 5f,
        observedTimestampMs = raisedAt, syncState = "QUEUED_OFFLINE"
    )
    private var store = openStore()

    @Test
    fun `repeats the last position after the phone restarts, without claiming accuracy`() = runBlocking {
        store.start(TOKEN, "FIRE", raisedAt)
        store.recordSent(TOKEN, 13.15, 123.75, 8f, isOnServer = false, nowMs = raisedAt + MINUTE)
        store = openStore()

        assertFalse(repeatAt(raisedAt + 30 * MINUTE))
        assertTrue(repeatAt(raisedAt + 31 * MINUTE))

        val packet = queued.single()
        assertEquals(13.15, packet.latitude, 1e-6)
        assertEquals("FIRE", packet.emergencyType)
        assertEquals(TOKEN, packet.transportTokenHex)
        assertEquals(BleMeshPacketCodec.UNKNOWN_ACCURACY, packet.horizontalAccuracyMeters)
        assertFalse("The next repeat waits a full interval", repeatAt(raisedAt + 60 * MINUTE))
        assertTrue(repeatAt(raisedAt + 61 * MINUTE))
    }

    @Test
    fun `keeps the accuracy while the app is still running`() = runBlocking {
        store.start(TOKEN, "MEDICAL", raisedAt)
        store.recordSent(TOKEN, 13.15, 123.75, 8f, isOnServer = false, nowMs = raisedAt)

        assertTrue(repeatAt(raisedAt + 30 * MINUTE))
        assertEquals(8, queued.single().horizontalAccuracyMeters)
    }

    @Test
    fun `uses the original position when no later one got out`() = runBlocking {
        store.start(TOKEN, "MEDICAL", raisedAt)

        assertTrue(repeatAt(raisedAt + 30 * MINUTE))
        assertEquals(13.14, queued.single().latitude, 1e-6)
    }

    @Test
    fun `repeats an SOS that never had a position`() = runBlocking {
        report = report.copy(latitude = null, longitude = null, gpsAccuracyMeters = null, locationSource = "UNKNOWN")
        store.start(TOKEN, "MEDICAL", raisedAt)

        assertTrue(repeatAt(raisedAt + 30 * MINUTE))
        assertFalse(repeatAt(raisedAt + 31 * MINUTE))
        assertTrue(repeatAt(raisedAt + 60 * MINUTE))
        assertEquals(LocationSource.UNKNOWN, queued.first().locationSource)
        assertEquals(BleMeshPacketCodec.UNKNOWN_ACCURACY, queued.first().horizontalAccuracyMeters)
    }

    @Test
    fun `stops repeating the original SOS once the server has it`() = runBlocking {
        store.start(TOKEN, "MEDICAL", raisedAt)
        assertTrue(repeatAt(raisedAt + 30 * MINUTE))

        report = report.copy(serverIncidentId = 7L)
        assertFalse(repeatAt(raisedAt + 60 * MINUTE))
    }

    @Test
    fun `starting the same SOS again keeps its last position`() = runBlocking {
        store.start(TOKEN, "MEDICAL", raisedAt)
        store.recordSent(TOKEN, 13.15, 123.75, 8f, isOnServer = false, nowMs = raisedAt)
        store.start(TOKEN, "MEDICAL", raisedAt + 10 * MINUTE)

        assertTrue(repeatAt(raisedAt + 30 * MINUTE))
        assertEquals(13.15, queued.single().latitude, 1e-6)
    }

    @Test
    fun `closed SOS is forgotten`() = runBlocking {
        store.start(TOKEN, "MEDICAL", raisedAt)
        closed = true

        assertFalse(repeatAt(raisedAt + 30 * MINUTE))
        assertNull(openStore().active())
    }

    @Test
    fun `does not repeat what the server has, internet-only reports, or an SOS older than three days`() = runBlocking {
        store.start(TOKEN, "MEDICAL", raisedAt)
        assertFalse(repeatAt(raisedAt + 73 * 60 * MINUTE))

        report = report.copy(serverIncidentId = 7L)
        assertFalse(repeatAt(raisedAt + 30 * MINUTE))

        report = report.copy(serverIncidentId = null, syncState = "PENDING_INTERNET")
        assertFalse(repeatAt(raisedAt + 30 * MINUTE))

        report = report.copy(syncState = "QUEUED_OFFLINE")
        store.recordSent(TOKEN, 13.15, 123.75, 8f, isOnServer = true, nowMs = raisedAt)
        assertFalse(repeatAt(raisedAt + 30 * MINUTE))
        assertTrue(queued.isEmpty())
    }

    private suspend fun repeatAt(nowMs: Long): Boolean {
        val relayDao = object : FakeRelayDao() {
            override suspend fun isTokenTerminal(token: String) = closed
            override suspend fun enqueueRelay(packet: RelayQueueEntity): Long {
                queued += BleMeshPacketCodec.decode(packet.payloadBytesHex.meshHexToBytesOrNull()!!)!!
                return 1L
            }
        }
        val reportDao = Proxy.newProxyInstance(
            ReportDao::class.java.classLoader, arrayOf(ReportDao::class.java)
        ) { _, method, _ -> if (method.name == "getReportByToken") report else error(method.name) } as ReportDao
        return SosKeepAlive(store, SosLocationRelay(BleRelayScheduler(relayDao), relayDao), relayDao, reportDao)
            .repeatIfDue("DEV-ANDROID-0123456789abcdef", nowMs)
    }

    /** A new store over the same saved values, as after a restart. */
    private fun openStore(): ActiveSosStore = ActiveSosStore(fakePreferences())

    private fun fakePreferences(): SharedPreferences {
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)
        ) { _, method, args ->
            when (method.name) {
                "clear" -> editor.also { disk.clear() }
                "apply" -> null
                else -> editor.also { disk[args[0] as String] = args[1] }
            }
        } as SharedPreferences.Editor
        return Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            when (method.name) {
                "edit" -> editor
                "contains" -> args[0] in disk
                else -> disk[args[0]] ?: args[1]
            }
        } as SharedPreferences
    }

    private companion object {
        const val MINUTE = 60_000L
        const val TOKEN = "a73c91f2084d"
    }
}
