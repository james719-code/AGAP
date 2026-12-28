package com.travelingsalesman.agap.worker

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.Data
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker.Result
import androidx.work.ProgressUpdater
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.utils.taskexecutor.TaskExecutor
import com.travelingsalesman.agap.core.bluetooth.FakeRelayDao
import com.travelingsalesman.agap.core.sync.QueuedUploadRateLimiter
import com.travelingsalesman.agap.core.sync.ThrottleConfig
import com.travelingsalesman.agap.core.util.DeviceIdProvider
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.entity.LocalIncidentReportEntity
import com.travelingsalesman.agap.data.remote.IncidentReportApiService
import com.travelingsalesman.agap.data.remote.dto.CreateReportRequestDto
import com.travelingsalesman.agap.data.remote.dto.CreateReportResponseDto
import com.travelingsalesman.agap.data.repository.FakeReportDao
import com.travelingsalesman.agap.data.repository.TelemetryRepository
import com.travelingsalesman.agap.domain.usecase.FlushPendingPacketsUseCase
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** Uploads the SOS and reports of this phone's owner that are still waiting. */
class UplinkFlushWorkerTest {

    @Test
    fun `refused report does not hold up the SOS behind it`() = runBlocking {
        val phone = Phone("bad", "good")
        phone.answers["bad"] = 400

        assertEquals("It does not start the next run", Result.success(), phone.upload())

        assertEquals(listOf("bad", "good"), phone.sent)
        assertEquals("A refused report is kept", listOf("bad"), phone.waiting)
    }

    @Test
    fun `refused reports wait, then go again after all others`() = runBlocking {
        val phone = Phone("a", "b")
        phone.answers += mapOf("a" to 400, "b" to 400)
        phone.upload()
        phone.upload()
        assertEquals("Too soon after the refusal", listOf("a", "b"), phone.sent)

        phone.report("new")
        phone.wait(ThrottleConfig.REFUSED_RETRY_INTERVAL)
        phone.answers -= "a"
        phone.upload()
        assertEquals(listOf("new", "a", "b"), phone.sent.drop(2))
        assertEquals("The updated server accepts one of them", listOf("b"), phone.waiting)
    }

    @Test
    fun `refused report does not wait for a clock that was set back`() = runBlocking {
        val phone = Phone("refused")
        phone.answers["refused"] = 400
        phone.upload()

        phone.wait((-1).hours)
        phone.upload()

        assertEquals(listOf("refused", "refused"), phone.sent)
    }

    @Test
    fun `refused reports count towards the limit of a run`() = runBlocking {
        val uuids = (0..ThrottleConfig.BATCH_SIZE).map { "report-$it" }
        val phone = Phone(*uuids.toTypedArray())
        phone.answers += uuids.associateWith { 400 }

        phone.upload()

        assertEquals(uuids.dropLast(1), phone.sent)
    }

    @Test
    fun `any other failure stops the run and is retried later`() = runBlocking {
        for (answer in listOf(NO_CONNECTION, 401, 403, 404, 409, 429, 500, 503)) {
            val phone = Phone("first", "second")
            phone.answers["first"] = answer

            assertEquals("$answer", Result.retry(), phone.upload())
            assertEquals("$answer", listOf("first"), phone.sent)
            assertEquals("$answer", listOf("first", "second"), phone.waiting)
        }
    }

    /** A phone with unsent reports, oldest first, and a server that accepts all but [answers]. */
    private class Phone(vararg uuids: String) {
        val answers = mutableMapOf<String, Int>()
        val sent = mutableListOf<String>()
        private val reportDao = FakeReportDao()

        init {
            uuids.forEachIndexed { index, uuid -> report(uuid, at = 1_000L + index) }
        }

        val waiting: List<String>
            get() = reportDao.reports.filter { it.syncState != "SYNCED" }.map { it.reportUuid }

        fun report(uuid: String, at: Long = 2_000) {
            reportDao.reports += LocalIncidentReportEntity(
                reportUuid = uuid, transportToken = "token-$uuid", incidentUuid = null,
                submissionType = "QUICK_SOS", observedTimestampMs = at, syncState = "QUEUED_OFFLINE"
            )
        }

        /** Lets time pass for the refused reports. */
        fun wait(time: Duration) {
            reportDao.reports.replaceAll { it.copy(refusedAtMs = it.refusedAtMs?.minus(time.inWholeMilliseconds)) }
        }

        suspend fun upload(): Result {
            val authTokenManager = AuthTokenManager(
                fake<DataStore<Preferences>> { _, _ -> flowOf(preferencesOf(stringPreferencesKey("auth_token") to "signed-in")) },
                DeviceIdProvider(context)
            )
            val rateLimiter = QueuedUploadRateLimiter(context)
            val relayDao = FakeRelayDao()
            return UplinkFlushWorker(
                context = context,
                params = workerParameters(),
                flushPendingPacketsUseCase = FlushPendingPacketsUseCase(
                    telemetryRepository = fake<TelemetryRepository> { name, _ ->
                        when (name) {
                            "getNextPendingPacket" -> null
                            "hasPendingPackets" -> false
                            else -> error("Unexpected TelemetryRepository.$name")
                        }
                    },
                    authTokenManager = authTokenManager,
                    serverConfigManager = ServerConfigManager(context),
                    relayDao = relayDao,
                    uploadRateLimiter = rateLimiter
                ),
                reportDao = reportDao,
                relayDao = relayDao,
                reportApiService = server,
                serverConfigManager = ServerConfigManager(context),
                authTokenManager = authTokenManager,
                uploadRateLimiter = rateLimiter
            ).doWork()
        }

        private val server = object : IncidentReportApiService {
            override suspend fun createReport(request: CreateReportRequestDto): Response<CreateReportResponseDto> {
                sent += request.reportUuid
                return when (val code = answers[request.reportUuid]) {
                    null -> Response.success(CreateReportResponseDto(success = true))
                    NO_CONNECTION -> throw IOException("No connection")
                    else -> Response.error(code, "Report was not accepted".toResponseBody())
                }
            }
        }
    }

    private companion object {
        const val NO_CONNECTION = 0

        /** Remembers no earlier upload, so the 30 seconds between uploads do not slow the tests down. */
        val context: Context = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = File(System.getProperty("java.io.tmpdir")!!, "agap-no-saved-settings")
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
                lateinit var editor: SharedPreferences.Editor
                editor = fake { _, _ -> editor }
                return fake { method, args -> if (method == "edit") editor else args[1] }
            }
        }

        fun workerParameters() = WorkerParameters(
            UUID.randomUUID(), Data.EMPTY, emptyList(), WorkerParameters.RuntimeExtras(), 0, 0,
            Runnable::run, EmptyCoroutineContext, fake<TaskExecutor> { name, _ -> error("Unexpected TaskExecutor.$name") },
            object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) = null
            },
            fake<ProgressUpdater> { name, _ -> error("Unexpected ProgressUpdater.$name") },
            fake<ForegroundUpdater> { name, _ -> error("Unexpected ForegroundUpdater.$name") }
        )

        /** Suspend functions work here because each fake answers without suspending. */
        inline fun <reified T> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
                answer(method.name, args ?: emptyArray())
            } as T
    }
}
