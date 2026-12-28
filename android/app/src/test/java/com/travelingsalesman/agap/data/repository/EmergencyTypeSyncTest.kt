package com.travelingsalesman.agap.data.repository

import com.travelingsalesman.agap.core.network.AgapApiService
import com.travelingsalesman.agap.core.util.Result
import com.travelingsalesman.agap.data.local.dao.EmergencyTypeDao
import com.travelingsalesman.agap.data.local.entity.EmergencyTypeEntity
import com.travelingsalesman.agap.data.remote.dto.EmergencyTypeDto
import com.travelingsalesman.agap.ui.components.toEmergencyTypeOptions
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

/** A type that an administrator removed on the web console must leave the choices on phones. */
class EmergencyTypeSyncTest {
    private val medical = EmergencyTypeDto(id = 1, code = "MEDICAL", name = "Medical")
    private val fire = EmergencyTypeDto(id = 2, code = "FIRE", name = "Fire")
    private val flood = EmergencyTypeDto(id = 6, code = "FLOOD", name = "Flood")

    /** The table on the server. It sends the active types only. */
    private var serverTypes = listOf(medical, fire, flood)
    private var answer = { Response.success(serverTypes.filter { it.isActive }) }

    private val dao = FakeEmergencyTypeDao()
    private val repository = EmergencyTypeRepositoryImpl(
        Proxy.newProxyInstance(
            AgapApiService::class.java.classLoader, arrayOf(AgapApiService::class.java)
        ) { _, method, _ -> if (method.name == "getEmergencyTypes") answer() else error(method.name) } as AgapApiService,
        dao
    )

    @Test
    fun aDeletedTypeIsNoLongerOfferedButKeepsItsName() = runBlocking {
        sync()
        assertEquals(listOf("Medical", "Fire", "Flood"), offered())

        serverTypes = listOf(medical, fire)
        sync()

        assertEquals(listOf("Medical", "Fire"), offered())
        assertEquals("Flood", dao.rows.value.single { it.code == "FLOOD" }.name)
    }

    @Test
    fun aSwitchedOffTypeIsNoLongerOffered() = runBlocking {
        sync()

        serverTypes = listOf(medical, fire.copy(isActive = false), flood)
        sync()

        assertEquals(listOf("Medical", "Flood"), offered())
    }

    @Test
    fun aTypeThatComesBackIsOfferedAgain() = runBlocking {
        sync()
        serverTypes = listOf(medical, fire, flood.copy(isActive = false))
        sync()

        serverTypes = listOf(medical, fire, flood)
        sync()

        assertEquals(listOf("Medical", "Fire", "Flood"), offered())
    }

    @Test
    fun aTypeThatWasDeletedAndAddedAgainIsOfferedOnce() = runBlocking {
        sync()

        // The server gives it a new id.
        serverTypes = listOf(medical, fire, flood.copy(id = 9, name = "Flash flood"))
        sync()

        assertEquals(listOf("Medical", "Fire", "Flash flood"), offered())
    }

    @Test
    fun anEmptyAnswerChangesNothing() = runBlocking {
        sync()
        val before = dao.rows.value

        serverTypes = emptyList()
        sync()
        repository.refreshEmergencyTypes()

        assertEquals(before, dao.rows.value)
    }

    @Test
    fun aRefreshRemovesTypesAndAFailedOneChangesNothing() = runBlocking {
        sync()
        serverTypes = listOf(medical, fire)
        repository.refreshEmergencyTypes()
        assertEquals(listOf("Medical", "Fire"), offered())
        val before = dao.rows.value

        val failures = listOf<() -> Response<List<EmergencyTypeDto>>>(
            { Response.error(500, "".toResponseBody()) },
            { throw IOException("No internet") }
        )
        failures.forEach { failure ->
            answer = failure
            val saved = repository.refreshEmergencyTypes() as Result.Success

            assertEquals(before, dao.rows.value)
            assertEquals(listOf("MEDICAL", "FIRE"), saved.data.map { it.code })
        }
    }

    /** What the sync worker does with the types in the answer of /sync/changes. */
    private suspend fun sync() = repository.syncEmergencyTypes(serverTypes.filter { it.isActive })

    /** The names that the SOS dial and the check-in screen show. */
    private suspend fun offered() =
        repository.getActiveEmergencyTypesFlow().first().toEmergencyTypeOptions().map { it.displayName }

    private class FakeEmergencyTypeDao : EmergencyTypeDao {
        val rows = MutableStateFlow(emptyList<EmergencyTypeEntity>())

        override suspend fun insertEmergencyTypes(emergencyTypes: List<EmergencyTypeEntity>) = rows.update { old ->
            (old.associateBy { it.id } + emergencyTypes.associateBy { it.id }).values.sortedBy { it.id }
        }

        override fun getActiveEmergencyTypesFlow() = rows.map { all -> all.filter { it.isActive } }
        override suspend fun getAllEmergencyTypes() = rows.value
        override suspend fun deleteAll() { rows.value = emptyList() }
        override suspend fun deactivateAll() = rows.update { all -> all.map { it.copy(isActive = false) } }
    }
}
