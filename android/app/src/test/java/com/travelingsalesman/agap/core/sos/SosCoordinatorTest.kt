package com.travelingsalesman.agap.core.sos

import com.travelingsalesman.agap.data.local.AppSession
import com.travelingsalesman.agap.domain.model.LocationSource
import com.travelingsalesman.agap.location.EmergencyLocationFix
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SosCoordinatorTest {
    private val now = AtomicLong(1_000_000L)
    private val sent = CopyOnWriteArrayList<Pair<String, EmergencyLocationFix>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var session = AppSession(isAuthenticated = true, role = "CITIZEN", isGuest = false)
    private var locate: suspend () -> EmergencyLocationFix = { FIX }
    private var deliver: suspend () -> String = { "Sent." }

    private val coordinator = SosCoordinator(
        session = { session },
        findLocation = { locate() },
        send = { code, _, fix ->
            sent += code to fix
            deliver()
        },
        scope = scope,
        clock = now::get,
        tickMs = 1L
    )

    @After
    fun stop() = scope.cancel()

    @Test
    fun `sends once after five seconds with the location found meanwhile`() = run {
        assertTrue(coordinator.startCountdown("fire", "Fire"))
        now.addAndGet(4_999)
        delay(20)
        assertTrue(sent.isEmpty())

        now.addAndGet(1)
        await { it.message == "Sent." }
        assertEquals(listOf("FIRE" to FIX), sent.toList())
        assertFalse(coordinator.state.value.isBusy)
    }

    @Test
    fun `cancel sends nothing`() = run {
        coordinator.startCountdown("FIRE", "Fire")
        coordinator.cancel()
        now.addAndGet(60_000)
        delay(20)

        assertTrue(sent.isEmpty())
        assertEquals("SOS cancelled. Nothing was sent.", coordinator.state.value.message)
    }

    @Test
    fun `send now skips the wait and a second trigger cannot send twice`() = run {
        val finish = CompletableDeferred<Unit>()
        deliver = { finish.await(); "Sent." }
        coordinator.startCountdown("FIRE", "Fire")
        assertFalse("Already counting down", coordinator.startCountdown("CRIME", "Crime"))
        coordinator.sendNow()
        coordinator.sendNow()
        assertFalse("Already sending", coordinator.startCountdown("CRIME", "Crime"))
        coordinator.cancel()
        finish.complete(Unit)
        await { it.message == "Sent." }

        assertEquals(listOf("FIRE"), sent.map { it.first })
    }

    @Test
    fun `picker sends nothing until a type is chosen and the cancel window ends`() = run {
        coordinator.requestPicker()
        await { it.pickerSecondsRemaining == 15 }
        coordinator.startCountdown("MEDICAL", "Medical")
        await { it.countdown != null && it.pickerSecondsRemaining == null }
        now.addAndGet(5_000)
        await { it.message == "Sent." }

        assertEquals(listOf("MEDICAL"), sent.map { it.first })
    }

    @Test
    fun `picker closes by itself without sending`() = run {
        coordinator.requestPicker()
        await { it.pickerSecondsRemaining != null }
        now.addAndGet(15_000)
        await { it.message == "No emergency was chosen. Nothing was sent." }

        assertNull(coordinator.state.value.pickerSecondsRemaining)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `using the list leaves at least 15 seconds and never fewer than before`() = run {
        coordinator.requestPicker(SosCoordinator.TILE_PICKER_TIMEOUT_MS)
        await { it.pickerSecondsRemaining == 30 }
        coordinator.keepPickerOpen()
        assertEquals(30, coordinator.state.value.pickerSecondsRemaining)

        now.addAndGet(28_000)
        await { it.pickerSecondsRemaining == 2 }
        coordinator.keepPickerOpen()
        assertEquals(15, coordinator.state.value.pickerSecondsRemaining)

        now.addAndGet(14_999)
        await { it.pickerSecondsRemaining == 1 }
        now.addAndGet(1)
        await { it.message == "No emergency was chosen. Nothing was sent." }
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `using the list does not bring back a closed picker`() = run {
        coordinator.requestPicker()
        await { it.pickerSecondsRemaining != null }
        coordinator.cancel()
        coordinator.keepPickerOpen()

        assertNull(coordinator.state.value.pickerSecondsRemaining)
        assertFalse(coordinator.state.value.isBusy)
    }

    @Test
    fun `picker is only for signed-in citizens`() = run {
        for (other in listOf(
            AppSession(isAuthenticated = false, role = null, isGuest = true),
            AppSession(isAuthenticated = true, role = "RESPONDER", isGuest = false)
        )) {
            session = other
            coordinator.requestPicker()
            await { it.message == "Sign in with a citizen account to send an SOS." }
            assertFalse(coordinator.state.value.isBusy)
            coordinator.clearMessage()
        }
    }

    @Test
    fun `signing out during the countdown sends nothing`() = run {
        coordinator.startCountdown("FIRE", "Fire")
        session = AppSession(isAuthenticated = false, role = null, isGuest = false)
        coordinator.sendNow()
        await { it.message == "SOS not sent. You are signed out." }
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a failed location lookup still sends`() = run {
        locate = { throw SecurityException("no permission") }
        coordinator.startCountdown("FIRE", "Fire")
        coordinator.sendNow()
        await { it.message == "Sent." }
        assertEquals(LocationSource.UNKNOWN, sent.single().second.source)
    }

    @Test
    fun `a crash while sending is reported and does not block the next SOS`() = run {
        deliver = { throw IllegalStateException("disk full") }
        coordinator.startCountdown("FIRE", "Fire")
        coordinator.sendNow()
        await { it.message == "SOS could not be sent. Try again or call 911." }
        assertTrue(coordinator.startCountdown("FIRE", "Fire"))
    }

    private fun run(block: suspend CoroutineScope.() -> Unit) = runBlocking { block() }

    private suspend fun await(condition: (SosAlertState) -> Boolean) {
        withTimeout(5_000) { coordinator.state.first(condition) }
    }

    private companion object {
        val FIX = EmergencyLocationFix(LocationSource.GPS, 13.14, 123.74, 5f, 1L)
    }
}
