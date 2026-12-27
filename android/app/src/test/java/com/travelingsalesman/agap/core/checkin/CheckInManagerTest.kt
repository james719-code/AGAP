package com.travelingsalesman.agap.core.checkin

import com.travelingsalesman.agap.data.remote.ArmCheckInDto
import com.travelingsalesman.agap.data.remote.CheckInApiService
import com.travelingsalesman.agap.data.remote.CheckInPositionDto
import com.travelingsalesman.agap.data.remote.CheckInReplyDto
import com.travelingsalesman.agap.data.remote.CheckInTimerDto
import com.travelingsalesman.agap.data.remote.ExtendCheckInDto
import com.travelingsalesman.agap.data.remote.ServerTimerDto
import com.travelingsalesman.agap.domain.model.LocationSource
import com.travelingsalesman.agap.location.EmergencyLocationFix
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class CheckInManagerTest {
    private val minute = 60_000L
    private var now = Instant.parse("2026-12-27T12:00:00Z").toEpochMilli()
    private var online = true
    private var user: Long? = 7L
    private var fix: EmergencyLocationFix? = null
    private val sent = mutableListOf<CheckInTimer>()
    private val alerts = FakeAlerts()
    private val server = FakeServer()
    private val store = CheckInStore(null)
    private val manager = CheckInManager(
        store = store, api = server, alerts = alerts, userId = { user }, mayUseInternet = { online },
        findLocation = { fix }, sendSos = { sent += it; "sent" }, clock = { now },
        scope = CoroutineScope(Dispatchers.Unconfined)
    )

    private fun arm(minutes: Long = 60) = runBlocking { manager.arm(now + minutes * minute, "MEDICAL", " Walking home ") }

    @Test
    fun armedOnline_isProtectedOnlyWhileTheServerTimerRuns() {
        assertEquals(CheckInResult.DONE, arm())
        assertTrue(store.timer.value!!.isServerProtected)
        assertEquals("Walking home", server.timer!!.note)

        server.running = false
        runBlocking { manager.sync() }
        assertFalse(store.timer.value!!.isServerProtected)
    }

    @Test
    fun missedCheckIn_remindsThenSendsOneSosWithTheArmedIds() = runBlocking {
        arm()
        val armed = store.timer.value!!
        assertEquals(armed.dueAtMs - 5 * minute, alerts.alarmAt)

        now = alerts.alarmAt!!
        manager.onAlarm()
        now = alerts.alarmAt!!
        assertEquals(armed.dueAtMs, now)
        manager.onAlarm()
        assertEquals(listOf("reminder", "due"), alerts.shown)
        assertTrue(sent.isEmpty())

        now = alerts.alarmAt!!
        assertEquals(armed.dueAtMs + 5 * minute, now)
        List(4) { async(Dispatchers.Default) { manager.onAlarm() } }.awaitAll()
        assertEquals(1, sent.size)
        assertEquals(armed.reportUuid, sent.single().reportUuid)
        assertEquals(armed.transportToken, sent.single().transportToken)
        assertEquals(CheckInStatus.RAISED, store.timer.value!!.status)
        assertNull(alerts.alarmAt)
        assertEquals(CheckInResult.SOS_ALREADY_SENT, manager.checkIn())
    }

    @Test
    fun armedOffline_stillSendsFromThePhone() = runBlocking {
        online = false
        arm()
        assertFalse(store.timer.value!!.isServerProtected)
        assertTrue(alerts.retryRequested)
        now = store.timer.value!!.raiseAtMs
        manager.onAlarm()
        assertEquals(1, sent.size)
    }

    @Test
    fun checkIn_stopsEverything() = runBlocking {
        arm()
        assertEquals(CheckInResult.DONE, manager.checkIn())
        assertNull(store.timer.value)
        assertNull(alerts.alarmAt)
        assertEquals("CHECKED_IN", server.timer!!.status)
        now += 120 * minute
        manager.onAlarm()
        assertTrue(sent.isEmpty())
    }

    @Test
    fun offlineCheckIn_isKeptUntilTheServerHasIt() = runBlocking {
        arm()
        online = false
        manager.checkIn()
        assertEquals(CheckInStatus.CHECKED_IN, store.timer.value!!.status)
        assertFalse(manager.sync())
        online = true
        assertTrue(manager.sync())
        assertNull(store.timer.value)
        assertEquals("CHECKED_IN", server.timer!!.status)
    }

    @Test
    fun offlineCheckIn_afterTheServerSentTheSos_isNotShownAsSafe() = runBlocking {
        arm()
        online = false
        manager.checkIn()
        server.timer = server.timer!!.copy(status = "RAISED")
        online = true
        manager.sync()
        assertEquals(CheckInStatus.RAISED, store.timer.value!!.status)
        assertEquals("raised", alerts.shown.last())
        assertTrue(sent.isEmpty())
    }

    @Test
    fun timerTheServerNeverHeardOf_endsWithTheCheckIn() = runBlocking {
        online = false
        arm()
        manager.checkIn()
        assertNull(store.timer.value)
    }

    @Test
    fun lostReplyToArming_stillTellsTheServerAboutTheCheckIn() = runBlocking {
        server.losesReplies = true
        arm()
        server.losesReplies = false
        assertEquals("ARMED", server.timer!!.status)
        manager.checkIn()
        assertEquals("CHECKED_IN", server.timer!!.status)
        assertNull(store.timer.value)
    }

    @Test
    fun extendedOffline_isUnprotectedUntilSynced() = runBlocking {
        arm()
        val due = store.timer.value!!.dueAtMs
        online = false
        manager.extend(30 * minute)
        assertEquals(due + 30 * minute, store.timer.value!!.dueAtMs)
        assertEquals(due + 25 * minute, alerts.alarmAt)
        assertFalse(store.timer.value!!.isServerProtected)
        online = true
        manager.sync()
        assertTrue(store.timer.value!!.isServerProtected)
    }

    @Test
    fun newPosition_reachesTheServer_andOlderOnesAreIgnored() = runBlocking {
        fix = position(13.1, now - minute)
        arm()
        assertEquals(13.1, server.timer!!.latitude!!, 0.0)
        fix = position(13.2, now)
        manager.resume()
        assertEquals(13.2, server.timer!!.latitude!!, 0.0)
        fix = position(13.3, now - 2 * minute)
        manager.resume()
        assertEquals(13.2, store.timer.value!!.latitude!!, 0.0)
    }

    @Test
    fun checkedInOnAnotherPhone_sendsNothing() = runBlocking {
        arm()
        server.timer = server.timer!!.copy(status = "CHECKED_IN")
        now = store.timer.value!!.raiseAtMs
        manager.onAlarm()
        assertTrue(sent.isEmpty())
        assertNull(store.timer.value)
    }

    @Test
    fun phoneOffPastTheDeadline_asksBeforeSending() = runBlocking {
        online = false
        arm()
        now = store.timer.value!!.raiseAtMs + 60 * minute
        manager.resume()
        assertTrue(sent.isEmpty())
        assertEquals("due", alerts.shown.last())
        assertEquals(now + 5 * minute, alerts.alarmAt)
        now = alerts.alarmAt!!
        manager.onAlarm()
        assertEquals(1, sent.size)
    }

    @Test
    fun stoppedWhileSending_sendsAfterRestart() = runBlocking {
        arm()
        store.set(store.timer.value!!.copy(status = CheckInStatus.RAISING))
        manager.resume()
        assertEquals(1, sent.size)
        assertEquals(CheckInStatus.RAISED, store.timer.value!!.status)
    }

    @Test
    fun timerSetBeforeReinstalling_isTakenBack() = runBlocking {
        arm()
        val before = store.timer.value!!
        store.set(null)
        manager.sync()
        assertEquals(before.reportUuid, store.timer.value!!.reportUuid)
        assertEquals(before.dueAtMs - 5 * minute, alerts.alarmAt)
    }

    @Test
    fun timerOnAnotherPhone_replacesTheNewOne() = runBlocking {
        arm()
        val first = store.timer.value!!.reportUuid
        store.set(null)
        assertEquals(CheckInResult.ALREADY_ACTIVE, arm(90))
        assertEquals(first, store.timer.value!!.reportUuid)
    }

    @Test
    fun serverWithoutTimers_leavesThePhoneInCharge() = runBlocking {
        server.missing = true
        arm()
        assertFalse(store.timer.value!!.isServerProtected)
        assertTrue(manager.sync())
        manager.checkIn()
        assertNull(store.timer.value)
    }

    @Test
    fun signedOut_savesTheSosAndSaysSo() = runBlocking {
        online = false
        arm()
        user = null
        now = store.timer.value!!.raiseAtMs
        manager.onAlarm()
        assertEquals(1, sent.size)
        assertTrue(alerts.lastMessage!!.contains("signed out"))
    }

    @Test
    fun timesOutsideTheLimits_areRefused() {
        assertEquals(CheckInResult.INVALID_TIME, arm(9))
        assertEquals(CheckInResult.INVALID_TIME, arm(24 * 60 + 1))
        assertNull(store.timer.value)
        assertEquals(CheckInResult.DONE, arm(10))
        assertEquals(CheckInResult.ALREADY_ACTIVE, arm(20))
    }

    @Test
    fun inexactAlarms_neverRunMuchLateEvenWhenEachIsDelayed() {
        val target = now + 24 * 60 * minute
        var wakes = 0
        while (now < target) {
            val at = inexactAlarmAt(now, target)
            assertTrue(at > now)
            now = at + (at - now) * 3 / 4
            wakes++
        }
        assertTrue(now - target <= 9 * minute)
        assertTrue(wakes < 12)
    }

    @Test
    fun description_startsWithTheWordsDispatchersScreensLookFor() {
        val timer = CheckInTimer("a", "b", "MEDICAL", "Jeepney", Instant.parse("2026-12-27T13:30:00Z").toEpochMilli())
        assertEquals(
            "Missed check-in. The person did not check in by 2026-12-27 21:30 (Philippine time). " +
                "Note: Jeepney No position was available.",
            missedCheckInDescription(timer, null)
        )
        assertTrue(missedCheckInDescription(timer, timer.dueAtMs).endsWith("Last position recorded 2026-12-27 21:30 (Philippine time)."))
        assertNotNull(Json.decodeFromString<CheckInTimer>(Json.encodeToString(timer)))
    }

    private fun position(latitude: Double, atMs: Long) = EmergencyLocationFix(
        source = LocationSource.GPS, latitude = latitude, longitude = 123.7, accuracyMeters = 10f, timestampMillis = atMs
    )

    private class FakeAlerts : CheckInAlerts {
        var alarmAt: Long? = null
        var retryRequested = false
        var lastMessage: String? = null
        val shown = mutableListOf<String>()
        override fun setAlarm(atMs: Long) { alarmAt = atMs }
        override fun cancelAlarm() { alarmAt = null }
        override fun showReminder(timer: CheckInTimer) { shown += "reminder" }
        override fun showDue(timer: CheckInTimer) { shown += "due" }
        override fun showRaised(message: String) { shown += "raised"; lastMessage = message }
        override fun clearNotification() = Unit
        override fun retrySyncWhenOnline() { retryRequested = true }
    }

    /** Behaves as docs/features/check-in-timer.md describes. */
    private class FakeServer : CheckInApiService {
        var timer: CheckInTimerDto? = null
        var running = true
        var losesReplies = false
        var missing = false

        private fun reply(status: Int = 200, code: String? = null): Response<CheckInReplyDto> {
            if (losesReplies) throw IOException("lost")
            val body = CheckInReplyDto(timer, ServerTimerDto(running), code)
            return if (status < 300) Response.success(body)
            else Response.error(status, Json.encodeToString(body).toResponseBody())
        }

        private fun change(uuid: String, change: (CheckInTimerDto) -> CheckInTimerDto): Response<CheckInReplyDto> {
            val current = timer
            if (missing || current?.reportUuid != uuid) return Response.error(404, "{}".toResponseBody())
            if (current.status == "RAISED") return reply(409, "SOS_ALREADY_RAISED")
            if (current.status != "ARMED") return reply(409, "TIMER_CLOSED")
            timer = change(current)
            return reply()
        }

        override suspend fun latest() =
            if (missing) Response.error(404, "{}".toResponseBody()) else reply()

        override suspend fun arm(request: ArmCheckInDto): Response<CheckInReplyDto> {
            if (missing) return Response.error(404, "{}".toResponseBody())
            if (timer?.status == "ARMED" && timer?.reportUuid != request.reportUuid) return reply(409, "TIMER_ACTIVE")
            timer = CheckInTimerDto(
                request.reportUuid, request.transportToken, "ARMED", request.dueAt, request.emergencyType, request.note,
                request.latitude, request.longitude, request.gpsAccuracyMeters, request.locationObservedAt
            )
            return reply()
        }

        override suspend fun checkIn(reportUuid: String) = change(reportUuid) { it.copy(status = "CHECKED_IN") }

        override suspend fun extend(reportUuid: String, request: ExtendCheckInDto) =
            change(reportUuid) { it.copy(dueAt = request.dueAt) }

        override suspend fun updateLocation(reportUuid: String, request: CheckInPositionDto) = change(reportUuid) {
            it.copy(latitude = request.latitude, longitude = request.longitude, locationObservedAt = request.locationObservedAt)
        }
    }
}
