package com.travelingsalesman.agap.data.repository

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.travelingsalesman.agap.core.network.AgapApiService
import com.travelingsalesman.agap.core.network.NetworkModule
import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.data.local.dao.MeshDeliveryEventDao
import com.travelingsalesman.agap.data.local.dao.PendingPacketDao
import com.travelingsalesman.agap.data.local.entity.MeshDeliveryEventEntity
import com.travelingsalesman.agap.data.remote.dto.MeshDeliveryEventsBatchRequestDto
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import java.lang.reflect.Proxy

/** Uploads a phone's relay history through the app's own Retrofit and JSON setup. */
class MeshHistoryUploadTest {

    private val json = NetworkModule.provideJson()
    private val uploaded = mutableListOf<MeshDeliveryEventsBatchRequestDto>()
    private val synced = mutableListOf<Any?>()

    @Test
    fun relayedRepliesAreUploadedWithoutTheirCode() = runBlocking {
        upload("SOS", "ACK:1", "STATUS:6", "ACK", "STATUS")

        assertEquals(listOf("SOS", "ACK", "STATUS", "ACK", "STATUS"), uploaded.single().events.map { it.packetType })
    }

    @Test
    fun acceptedHistoryIsNotSentAgain() = runBlocking {
        val result = upload("SOS", "ANNOUNCEMENT:112")

        assertEquals(Result.Success(1), result)
        assertEquals(listOf<Any?>(listOf(1L, 2L)), synced)
    }

    private suspend fun upload(vararg storedTypes: String): Result<Int> {
        val stored = storedTypes.mapIndexed { index, type ->
            MeshDeliveryEventEntity(id = index + 1L, packetHash = "a73c91f2084d", packetType = type, eventType = "RELAYED")
        }
        return TelemetryRepositoryImpl(
            apiService = hostedApi(),
            pendingPacketDao = fake<PendingPacketDao> { name, _ -> error("Unexpected PendingPacketDao.$name") },
            meshDeliveryEventDao = fake<MeshDeliveryEventDao> { name, args ->
                when (name) {
                    "getUnsyncedEvents" -> stored
                    "markSynced" -> Unit.also { synced += args[0] }
                    else -> error("Unexpected MeshDeliveryEventDao.$name")
                }
            }
        ).flushUnsyncedMeshDeliveryEvents()
    }

    /** Answers as `functions/shared/mobile.mjs` does, without a network. */
    private fun hostedApi(): AgapApiService {
        val type = "application/json".toMediaType()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val body = Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
            uploaded += json.decodeFromString<MeshDeliveryEventsBatchRequestDto>(body)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"status":"accepted","recorded":1}""".toResponseBody(type)).build()
        }.build()
        return Retrofit.Builder().baseUrl("https://agap.example/api/v1/").client(client)
            .addConverterFactory(json.asConverterFactory(type)).build().create(AgapApiService::class.java)
    }

    /** Suspend functions work here because each fake answers without suspending. */
    private inline fun <reified T> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, args ?: emptyArray())
        } as T
}
