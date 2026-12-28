package com.travelingsalesman.agap.core.push

import com.travelingsalesman.agap.data.local.inMemorySession
import com.travelingsalesman.agap.data.local.signIn
import com.travelingsalesman.agap.data.remote.AuthApiService
import com.travelingsalesman.agap.data.remote.dto.PushRegistrationDto
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class PushRegistrationTest {
    private val session = inMemorySession()
    private val firebase = mutableListOf<String>()
    private val server = mutableListOf<String>()
    private var answer: () -> Response<Unit> = { Response.success(Unit) }

    private val registration = PushRegistration(
        session,
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AuthApiService::class.java)) { _, method, args ->
            check(method.name == "registerForPush")
            server += (args[0] as PushRegistrationDto).installationId
            answer()
        } as AuthApiService,
        object : PushProvider {
            override fun register() { firebase += "register" }
            override fun unregister() { firebase += "unregister" }
        }
    )

    @Test
    fun `the server learns of a phone once, and again when the session gets a new token`() = runBlocking {
        session.signIn(token = "first")
        registration.ensure()
        registration.tellServer("phone")
        registration.ensure()
        assertEquals(listOf("register"), firebase)

        session.replaceSessionTokens("first", "second", "refresh")
        registration.ensure()
        registration.tellServer("phone")
        session.clearAuthSession()
        session.signIn(token = "third")
        registration.ensure()

        assertEquals(List(3) { "register" }, firebase)
        assertEquals(listOf("phone", "phone"), server)
    }

    @Test
    fun `it is tried again after a failure, but not on a server without push`() = runBlocking {
        session.signIn()
        for (failure in listOf({ throw IOException("offline") }, { Response.error<Unit>(500, "".toResponseBody()) })) {
            answer = failure
            registration.tellServer("phone")
            registration.ensure()
        }
        assertEquals(listOf("register", "register"), firebase)

        answer = { Response.error(404, "".toResponseBody()) }
        registration.tellServer("phone")
        registration.ensure()
        assertEquals(listOf("register", "register"), firebase)
    }

    @Test
    fun `only the phone of a signed-in responder is known to Firebase`() = runBlocking {
        for (role in listOf(null, "CITIZEN", "ADMIN")) {
            role?.let { session.signIn(it) }
            registration.ensure()
            registration.tellServer("phone")
            registration.stopIfUnused()
        }
        assertEquals(List(3) { "unregister" }, firebase)
        assertEquals(emptyList<String>(), server)

        session.signIn("RESPONDER")
        registration.stopIfUnused()
        assertEquals(List(3) { "unregister" }, firebase)
    }
}
