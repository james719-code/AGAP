package com.travelingsalesman.agap.data.repository

import com.travelingsalesman.agap.core.bluetooth.BleMeshPacket
import com.travelingsalesman.agap.core.bluetooth.BleMeshPacketCodec
import com.travelingsalesman.agap.core.bluetooth.BleRelayScheduler
import com.travelingsalesman.agap.core.bluetooth.meshHexToBytesOrNull
import com.travelingsalesman.agap.data.local.entity.RelayQueueEntity
import com.travelingsalesman.agap.domain.usecase.SendSosUseCase
import com.travelingsalesman.agap.domain.usecase.SubmitIncidentReportUseCase
import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.data.local.dao.ReportDao
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.data.local.entity.LocalIncidentReportEntity
import com.travelingsalesman.agap.data.remote.IncidentReportApiService
import com.travelingsalesman.agap.data.remote.dto.CreateReportRequestDto
import com.travelingsalesman.agap.data.remote.dto.CreateReportResponseDto
import com.travelingsalesman.agap.domain.model.LocationSource
import com.travelingsalesman.agap.core.bluetooth.FakeRelayDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class FakeReportDao : ReportDao {
    val reports = mutableListOf<LocalIncidentReportEntity>()

    override suspend fun insertReport(report: LocalIncidentReportEntity) {
        reports.removeAll { it.reportUuid == report.reportUuid }
        reports.add(report)
    }

    override suspend fun getReportByUuid(uuid: String): LocalIncidentReportEntity? =
        reports.find { it.reportUuid == uuid }

    override suspend fun getReportByToken(token: String): LocalIncidentReportEntity? =
        reports.find { it.transportToken == token }

    override suspend fun addMissingPosition(token: String, latitude: Double, longitude: Double, accuracyMeters: Float?) {
        reports.replaceAll {
            if (it.transportToken == token && it.latitude == null && it.locationSource == "UNKNOWN") {
                it.copy(
                    latitude = latitude, longitude = longitude,
                    gpsAccuracyMeters = accuracyMeters, locationSource = "GPS"
                )
            } else it
        }
    }

    override suspend fun getReportByLogicalId(logicalId: String): LocalIncidentReportEntity? =
        reports.find { it.logicalId == logicalId }

    override suspend fun getPendingReports(): List<LocalIncidentReportEntity> =
        reports.filter { it.syncState != "SYNCED" }

    override suspend fun getNextPendingReport(): LocalIncidentReportEntity? =
        getPendingReports().minWithOrNull(compareBy({ it.refusedAtMs }, { it.observedTimestampMs }))

    override suspend fun hasPendingReports(): Boolean =
        getPendingReports().any { it.refusedAtMs == null }

    override suspend fun markRefused(uuid: String, atMs: Long) {
        reports.replaceAll { if (it.reportUuid == uuid) it.copy(refusedAtMs = atMs) else it }
    }

    override fun getAllReportsFlow(): Flow<List<LocalIncidentReportEntity>> =
        flowOf(reports)

    override fun observePendingReportCount(): Flow<Int> =
        flowOf(reports.count { it.syncState != "SYNCED" && it.refusedAtMs == null })

    override fun getRecentLocalSosHistoryFlow(limit: Int): Flow<List<LocalIncidentReportEntity>> =
        flowOf(reports.sortedByDescending { it.observedTimestampMs }.take(limit))

    override suspend fun deleteOldestReportsExceedingLimit(limit: Int): Int {
        if (reports.size <= limit) return 0
        val sorted = reports.sortedByDescending { it.observedTimestampMs }
        val toKeep = sorted.take(limit).map { it.reportUuid }.toSet()
        val initialSize = reports.size
        reports.retainAll { it.reportUuid in toKeep }
        return initialSize - reports.size
    }
}

class FakeIncidentReportApiService : IncidentReportApiService {
    var lastSubmittedDto: CreateReportRequestDto? = null
    var errorCode: Int? = null

    override suspend fun createReport(dto: CreateReportRequestDto): Response<CreateReportResponseDto> {
        lastSubmittedDto = dto
        errorCode?.let { return Response.error(it, "Report was not accepted".toResponseBody()) }
        return Response.success(
            CreateReportResponseDto(
                success = true,
                message = "Report received"
            )
        )
    }
}

class IncidentReportRepositoryTest {

    @Test
    fun submitReport_cloudErrors_keepTheReportPending() = runBlocking {
        for (status in listOf(409, 429, 503)) {
            val reportDao = FakeReportDao()
            val api = FakeIncidentReportApiService().apply { errorCode = status }
            val repository = IncidentReportRepository(reportDao, api, BleRelayScheduler(FakeRelayDao()))

            val result = repository.submitReport(SubmitReportParams(
                emergencyType = "MEDICAL",
                transmissionMode = TransmissionMode.FORCE_INTERNET
            ))

            assertTrue(result is Result.Error)
            assertEquals("PENDING_INTERNET", reportDao.reports.single().syncState)
            assertNull(reportDao.reports.single().refusedAtMs)
        }
    }

    @Test
    fun refusedReport_isNotOnlyWaitingForANearbyDevice() = runBlocking {
        for ((status, delivery) in listOf(400 to ReportDelivery.REFUSED_BY_SERVER, 503 to ReportDelivery.QUEUED_FOR_RELAY)) {
            val reportDao = FakeReportDao()
            val relayDao = CountingRelayDao()
            val api = FakeIncidentReportApiService().apply { errorCode = status }

            val result = IncidentReportRepository(reportDao, api, BleRelayScheduler(relayDao))
                .submitReport(SubmitReportParams(emergencyType = "FLOOD")) as Result.Success

            assertEquals(delivery, result.data.delivery)
            assertEquals("$status", status == 400, result.data.message.startsWith("The server did not accept your report."))
            assertEquals("$status", status == 400, reportDao.reports.single().refusedAtMs != null)
            assertEquals("QUEUED_OFFLINE", reportDao.reports.single().syncState)
            assertEquals("A nearby phone may still get it through", 1, relayDao.queued)
        }
    }

    @Test
    fun refusedInternetOnlyReport_saysSoAndIsNotRelayed() = runBlocking {
        val reportDao = FakeReportDao()
        val relayDao = CountingRelayDao()
        val api = FakeIncidentReportApiService().apply { errorCode = 400 }

        val result = IncidentReportRepository(reportDao, api, BleRelayScheduler(relayDao)).submitReport(
            SubmitReportParams(emergencyType = "FLOOD", transmissionMode = TransmissionMode.FORCE_INTERNET)
        ) as Result.Error

        assertTrue(result.message, result.message!!.startsWith("The server did not accept your report."))
        assertEquals("PENDING_INTERNET", reportDao.reports.single().syncState)
        assertNotNull(reportDao.reports.single().refusedAtMs)
        assertEquals(0, relayDao.queued)
    }

    private class CountingRelayDao : FakeRelayDao() {
        var queued = 0
        override suspend fun enqueueRelay(packet: RelayQueueEntity): Long = (++queued).toLong()
    }

    @Test
    fun givenIds_areUsedOnlineAndOnTheMesh() = runBlocking {
        val uuid = "0b8f0c1e-2f6a-4d57-9a55-3c1f7b6d2e90"
        val token = "a1b2c3d4e5f6"
        val packets = mutableListOf<BleMeshPacket>()
        val relayDao = object : FakeRelayDao() {
            override suspend fun enqueueRelay(packet: RelayQueueEntity): Long {
                packets += BleMeshPacketCodec.decode(packet.payloadBytesHex.meshHexToBytesOrNull()!!)!!
                return 1L
            }
        }
        for (isOnline in listOf(true, false)) {
            val dao = FakeReportDao()
            val api = FakeIncidentReportApiService()
            IncidentReportRepository(dao, api, BleRelayScheduler(relayDao)).submitReport(SubmitReportParams(
                emergencyType = "MEDICAL", submissionType = "QUICK_SOS", description = "Missed check-in.",
                isOnline = isOnline, reportUuid = uuid, transportTokenHex = token
            ))
            assertEquals(uuid, dao.reports.single().reportUuid)
            assertEquals("Missed check-in.", dao.reports.single().description)
            if (isOnline) {
                assertEquals(token, api.lastSubmittedDto!!.transportToken)
                assertEquals("Missed check-in.", api.lastSubmittedDto!!.description)
            } else {
                assertEquals(token, packets.single().transportTokenHex)
            }
        }
    }

    @Test
    fun sosWithoutLocation_isUploadedAsUnknown() = runBlocking {
        val dao = FakeReportDao()
        val api = FakeIncidentReportApiService()
        val result = sendSos(IncidentReportRepository(dao, api, BleRelayScheduler(FakeRelayDao())), isOnline = true)

        assertTrue(result is Result.Success)
        val sent = api.lastSubmittedDto!!
        assertEquals("UNKNOWN", sent.locationSource)
        assertNull(sent.latitude)
        assertNull(sent.longitude)
        assertNull(sent.gpsAccuracyMeters)
        assertEquals("SYNCED", dao.reports.single().syncState)
    }

    @Test
    fun sosWithoutLocation_isQueuedForTheMeshAsUnknown() = runBlocking {
        val packets = mutableListOf<BleMeshPacket>()
        val relayDao = object : FakeRelayDao() {
            override suspend fun enqueueRelay(packet: RelayQueueEntity): Long {
                packets += BleMeshPacketCodec.decode(packet.payloadBytesHex.meshHexToBytesOrNull()!!)!!
                return 1L
            }
        }
        val dao = FakeReportDao()
        val api = FakeIncidentReportApiService()
        val result = sendSos(IncidentReportRepository(dao, api, BleRelayScheduler(relayDao)), isOnline = false)

        assertTrue(result is Result.Success)
        assertEquals(LocationSource.UNKNOWN, packets.single().locationSource)
        assertEquals(BleMeshPacketCodec.UNKNOWN_ACCURACY, packets.single().horizontalAccuracyMeters)
        assertEquals("QUEUED_OFFLINE", dao.reports.single().syncState)
        assertNull(api.lastSubmittedDto)
    }

    private suspend fun sendSos(repository: IncidentReportRepository, isOnline: Boolean) =
        SendSosUseCase(SubmitIncidentReportUseCase(repository))(
            emergencyType = "FIRE",
            latitude = null,
            longitude = null,
            accuracyMeters = 12f,
            isOnline = isOnline
        )

    @Test
    fun submitReport_online_createsAndSyncsReport() = runBlocking {
        val fakeDao = FakeReportDao()
        val fakeApi = FakeIncidentReportApiService()
        val repository = IncidentReportRepository(fakeDao, fakeApi, BleRelayScheduler(FakeRelayDao()))

        val params = SubmitReportParams(
            emergencyType = "MEDICAL",
            description = "Patient experiencing chest pain",
            locationSource = LocationSource.GPS,
            latitude = 13.1391,
            longitude = 123.7438,
            isOnline = true
        )

        val result = repository.submitReport(params)

        assertTrue(result is Result.Success)
        val successResult = result as Result.Success
        assertEquals(1, fakeDao.reports.size)
        assertEquals("SYNCED", fakeDao.reports.first().syncState)
        assertEquals("MEDICAL", fakeApi.lastSubmittedDto?.emergencyType)
        assertEquals(successResult.data.reportUuid, fakeApi.lastSubmittedDto?.reportUuid)
    }
}
