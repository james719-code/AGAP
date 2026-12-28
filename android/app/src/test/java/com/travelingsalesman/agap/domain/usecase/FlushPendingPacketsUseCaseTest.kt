package com.travelingsalesman.agap.domain.usecase

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.travelingsalesman.agap.core.bluetooth.FakeRelayDao
import com.travelingsalesman.agap.core.network.AgapApiService
import com.travelingsalesman.agap.core.network.NetworkModule
import com.travelingsalesman.agap.core.sync.QueuedUploadRateLimiter
import com.travelingsalesman.agap.core.sync.ThrottleConfig
import com.travelingsalesman.agap.core.util.DeviceIdProvider
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.dao.MeshDeliveryEventDao
import com.travelingsalesman.agap.data.local.dao.PendingPacketDao
import com.travelingsalesman.agap.data.local.entity.PendingPacketEntity
import com.travelingsalesman.agap.data.remote.dto.TelemetryUplinkRequest
import com.travelingsalesman.agap.data.repository.TelemetryRepositoryImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy

/** Uploads waiting packets through the app's own Retrofit and JSON setup. */
class FlushPendingPacketsUseCaseTest {

    @Test
    fun `refused packet does not hold up the SOS behind it`() = runBlocking {
        val gateway = Gateway("bad", "good")
        gateway.answers["bad"] = 400

        gateway.flush()

        assertEquals(listOf("bad", "good"), gateway.sent)
        assertEquals("A refused SOS is kept", listOf("bad"), gateway.waiting)
        assertFalse("It does not start the next run", gateway.hasPending())
    }

    @Test
    fun `refused packets go again after all others, one per attempt`() = runBlocking {
        val gateway = Gateway("a", "b")
        gateway.answers += mapOf("a" to 400, "b" to 400)
        gateway.flush()
        gateway.flush(retryRefused = true)
        assertEquals("Too soon after the last refusal", listOf("a", "b"), gateway.sent)

        gateway.receive("new")
        gateway.restartApp()
        gateway.flush()
        gateway.flush(retryRefused = true)
        assertEquals(listOf("new", "a"), gateway.sent.drop(2))

        gateway.restartApp()
        gateway.flush(retryRefused = true)
        assertEquals("They take turns", listOf("b"), gateway.sent.drop(4))

        gateway.answers.clear()
        gateway.restartApp()
        gateway.flush(retryRefused = true)
        assertEquals("The updated server accepts them", listOf("a", "b"), gateway.sent.drop(5))
        assertTrue(gateway.waiting.isEmpty())
    }

    @Test
    fun `position that came in during a refused upload goes out next`() = runBlocking {
        val gateway = Gateway("moving", "other")
        gateway.answers["moving"] = 400
        gateway.onUpload = {
            gateway.onUpload = {}
            gateway.answers.clear()
            gateway.receive("moving", at = 60_000)
        }

        gateway.flush()

        assertEquals(listOf("moving", "moving", "other"), gateway.sent)
        assertTrue(gateway.waiting.isEmpty())
    }

    @Test
    fun `refused packets count towards the limit of a run`() = runBlocking {
        val gateway = Gateway("bad", "good")
        gateway.answers["bad"] = 400

        assertEquals(1, gateway.flush(maxItems = 1))
        assertEquals(listOf("bad"), gateway.sent)
        assertTrue(gateway.hasPending())
    }

    @Test
    fun `any other failure stops the queue and is retried later`() = runBlocking {
        listOf(NO_CONNECTION, 401, 403, 404, 429, 500, 503).map { answer ->
            async(Dispatchers.IO) {
                val gateway = Gateway("first", "second")
                gateway.answers["first"] = answer

                assertEquals("$answer", -1, gateway.flush())
                assertEquals("$answer", listOf("first", "first", "first"), gateway.sent)
                assertEquals("$answer", listOf("first", "second"), gateway.waiting)
            }
        }.awaitAll()
        Unit
    }

    /** A phone with packets from other phones, oldest first, and a server that accepts all but [answers]. */
    private class Gateway(vararg hashes: String) {
        val answers = mutableMapOf<String, Int>()
        var onUpload: () -> Unit = {}
        val sent = mutableListOf<String>()
        private val queue = linkedMapOf<String, PendingPacketEntity>()
        private val json = NetworkModule.provideJson()
        private var upload = startApp()

        init {
            hashes.forEachIndexed { index, hash -> receive(hash, at = 1_000L + index) }
        }

        val waiting: List<String> get() = inOrder().map { it.packetHash }

        suspend fun hasPending(): Boolean = upload.hasPendingPackets()

        suspend fun flush(maxItems: Int = ThrottleConfig.BATCH_SIZE, retryRefused: Boolean = false): Int =
            upload(maxItems = maxItems, retryRefused = retryRefused)

        fun receive(hash: String, at: Long = 2_000) {
            queue[hash] = PendingPacketEntity(
                packetHash = hash, targetId = "BLE-BLE-BLE-BLE::$hash", emergencyType = "MEDICAL",
                latitude = 13.14, longitude = 123.74, timestamp = at, hopCount = 1,
                encryptedPayload = "", createdAt = queue[hash]?.createdAt ?: at
            )
        }

        /** The packets are saved. The time of the last refusal is not. */
        fun restartApp() {
            upload = startApp()
        }

        private fun inOrder() = queue.values.sortedWith(compareByDescending(PendingPacketEntity::priority).thenBy { it.createdAt })

        private fun startApp() = FlushPendingPacketsUseCase(
            telemetryRepository = TelemetryRepositoryImpl(
                apiService = hostedApi(),
                pendingPacketDao = fake<PendingPacketDao> { name, args ->
                    val same = args.size > 2 && queue[args[0]]?.timestamp == args[1]
                    when (name) {
                        "hasPendingPackets" -> queue.values.any { it.priority >= 0 }
                        "getNextPendingPacket" -> inOrder().firstOrNull()
                        "deleteUploaded" -> if (same) 1.also { queue.remove(args[0]) } else 0
                        "moveBehindOthers" -> if (same) queue.replaceAll { hash, packet ->
                            if (hash == args[0]) packet.copy(priority = minOf(packet.priority, 0) - 1) else packet
                        } else Unit
                        else -> error("Unexpected PendingPacketDao.$name")
                    }
                },
                meshDeliveryEventDao = fake<MeshDeliveryEventDao> { _, _ -> Unit }
            ),
            authTokenManager = AuthTokenManager(fake<DataStore<Preferences>> { _, _ -> emptyFlow<Preferences>() }, DeviceIdProvider(context)),
            serverConfigManager = ServerConfigManager(context),
            relayDao = FakeRelayDao(),
            uploadRateLimiter = QueuedUploadRateLimiter(context)
        )

        private fun hostedApi(): AgapApiService {
            val type = "application/json".toMediaType()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val body = Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
                val hash = json.decodeFromString<TelemetryUplinkRequest>(body).packetHash
                sent += hash
                val code = answers[hash] ?: 200
                onUpload()
                if (code == NO_CONNECTION) throw IOException("No connection")
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Answer")
                    .body((if (code == 200) """{"status":"accepted"}""" else """{"error":"Refused"}""").toResponseBody(type)).build()
            }.build()
            return Retrofit.Builder().baseUrl("https://agap.example/api/v1/").client(client)
                .addConverterFactory(json.asConverterFactory(type)).build().create(AgapApiService::class.java)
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

        /** Suspend functions work here because each fake answers without suspending. */
        inline fun <reified T> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
                answer(method.name, args ?: emptyArray())
            } as T
    }
}
