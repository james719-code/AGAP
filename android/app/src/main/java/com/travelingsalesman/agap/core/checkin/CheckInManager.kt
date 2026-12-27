package com.travelingsalesman.agap.core.checkin

import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.bluetooth.BleMeshPacketCodec
import com.travelingsalesman.agap.core.network.NetworkMonitor
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.data.remote.ArmCheckInDto
import com.travelingsalesman.agap.data.remote.CheckInApiService
import com.travelingsalesman.agap.data.remote.CheckInPositionDto
import com.travelingsalesman.agap.data.remote.CheckInReplyDto
import com.travelingsalesman.agap.data.remote.CheckInTimerDto
import com.travelingsalesman.agap.data.remote.ExtendCheckInDto
import com.travelingsalesman.agap.location.EmergencyLocationFix
import com.travelingsalesman.agap.location.LocationRepository
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import retrofit2.Response

/** Alarms, notifications and background work for the timer. */
interface CheckInAlerts {
    fun setAlarm(atMs: Long)
    fun cancelAlarm()
    fun showReminder(timer: CheckInTimer)
    fun showDue(timer: CheckInTimer)
    fun showRaised(message: String)
    fun clearNotification()
    fun retrySyncWhenOnline()
}

enum class CheckInResult { DONE, INVALID_TIME, ALREADY_ACTIVE, SOS_ALREADY_SENT }

/**
 * Runs the check-in timer on this phone and mirrors it to the server. The phone always sends
 * the SOS itself at the deadline; the server does the same when the phone cannot.
 */
@Singleton
class CheckInManager internal constructor(
    private val store: CheckInStore,
    private val api: CheckInApiService,
    private val alerts: CheckInAlerts,
    private val userId: suspend () -> Long?,
    private val mayUseInternet: suspend () -> Boolean,
    private val findLocation: suspend () -> EmergencyLocationFix?,
    private val sendSos: suspend (CheckInTimer) -> String,
    private val clock: () -> Long,
    private val scope: CoroutineScope
) {
    @Inject
    constructor(
        store: CheckInStore,
        api: CheckInApiService,
        alerts: AndroidCheckInAlerts,
        authTokenManager: AuthTokenManager,
        networkMonitor: NetworkMonitor,
        serverConfigManager: ServerConfigManager,
        locationRepository: LocationRepository,
        sender: CheckInSosSender
    ) : this(
        store = store,
        api = api,
        alerts = alerts,
        userId = { authTokenManager.userId.first() },
        mayUseInternet = {
            networkMonitor.canAccessDataService() &&
                serverConfigManager.getTransmissionMode() != TransmissionMode.FORCE_BLE_MESH
        },
        findLocation = { locationRepository.getBoundedLocationFix(LOCATION_TIMEOUT_MS) },
        sendSos = sender::send,
        clock = System::currentTimeMillis,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    )

    val timer: StateFlow<CheckInTimer?> = store.timer

    private val syncMutex = Mutex()
    private val raiseMutex = Mutex()
    private val errorJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun arm(dueAtMs: Long, emergencyType: String, note: String): CheckInResult {
        val existing = store.timer.value
        if (existing != null && existing.status != CheckInStatus.RAISED) return CheckInResult.ALREADY_ACTIVE
        val ahead = dueAtMs - clock()
        if (ahead < CheckInTimer.MIN_AHEAD_MS || ahead > CheckInTimer.MAX_AHEAD_MS) return CheckInResult.INVALID_TIME

        val timer = CheckInTimer(
            reportUuid = UUID.randomUUID().toString(),
            transportToken = BleMeshPacketCodec.generateTransportToken().joinToString("") { "%02x".format(it) },
            emergencyType = emergencyType,
            note = note.trim().take(CheckInTimer.MAX_NOTE_LENGTH),
            dueAtMs = dueAtMs,
            userId = userId()
        )
        // Saved with its alarm before anything slow, so it already works if the app is closed now.
        store.set(timer)
        alerts.clearNotification()
        alerts.setAlarm(timer.nextAlarmAt(clock()))
        refreshPosition(timer.reportUuid)
        syncOrRetry()
        // The server may answer that another timer of this person is already running.
        return if (store.timer.value?.reportUuid.let { it == null || it == timer.reportUuid }) {
            CheckInResult.DONE
        } else {
            CheckInResult.ALREADY_ACTIVE
        }
    }

    suspend fun checkIn(): CheckInResult {
        val current = store.timer.value ?: return CheckInResult.DONE
        val ended = store.update(current.reportUuid) {
            if (it.status != CheckInStatus.ARMED) it
            // Nothing to tell a server that never heard of it.
            else if (!it.serverMayHold) null
            else it.copy(status = CheckInStatus.CHECKED_IN)
        }
        if (ended?.status == CheckInStatus.RAISING || ended?.status == CheckInStatus.RAISED) {
            return CheckInResult.SOS_ALREADY_SENT
        }
        alerts.cancelAlarm()
        alerts.clearNotification()
        syncOrRetry()
        return if (store.timer.value?.status == CheckInStatus.RAISED) CheckInResult.SOS_ALREADY_SENT else CheckInResult.DONE
    }

    /** Adds time, counted from now if the due time has already passed. */
    suspend fun extend(byMs: Long): CheckInResult {
        val current = store.timer.value ?: return CheckInResult.INVALID_TIME
        val now = clock()
        val dueAtMs = maxOf(now, current.dueAtMs) + byMs
        if (dueAtMs - now > CheckInTimer.MAX_AHEAD_MS) return CheckInResult.INVALID_TIME
        val next = store.update(current.reportUuid) {
            if (it.status == CheckInStatus.ARMED) it.extendedTo(dueAtMs) else it
        }
        if (next?.status != CheckInStatus.ARMED) return CheckInResult.SOS_ALREADY_SENT
        alerts.clearNotification()
        alerts.setAlarm(next.nextAlarmAt(now))
        refreshPosition(next.reportUuid)
        syncOrRetry()
        return CheckInResult.DONE
    }

    /** Removes a timer whose SOS was sent from the screen. The SOS stays open. */
    fun dismissRaised() {
        val current = store.timer.value ?: return
        store.update(current.reportUuid) { if (it.status == CheckInStatus.RAISED) null else it }
        alerts.clearNotification()
    }

    suspend fun onAlarm() {
        val current = store.timer.value ?: return
        val now = clock()
        when {
            current.status == CheckInStatus.RAISING -> raise(current)
            current.status != CheckInStatus.ARMED -> return
            now >= current.raiseAtMs -> raise(current)
            else -> {
                if (now >= current.dueAtMs) alerts.showDue(current)
                else if (now >= current.dueAtMs - CheckInTimer.REMINDER_MS) alerts.showReminder(current)
                alerts.setAlarm(current.nextAlarmAt(now))
                refreshPosition(current.reportUuid)
                syncOrRetry()
            }
        }
    }

    /** Sets the alarm again after a restart, an update or a forced stop, and catches up. */
    suspend fun resume() {
        val current = store.timer.value
        val now = clock()
        if (current?.status == CheckInStatus.RAISING) {
            raise(current)
        } else if (current?.status == CheckInStatus.ARMED) {
            startOrAsk(current)
            refreshPosition(current.reportUuid)
        }
        syncOrRetry()
    }

    private suspend fun startOrAsk(timer: CheckInTimer) {
        val now = clock()
        if (now < timer.raiseAtMs + LATE_ALARM_MS) {
            alerts.setAlarm(timer.nextAlarmAt(now))
        } else if (timer.isServerProtected) {
            raise(timer)
        } else {
            // The phone was off past the deadline and nobody has been told. Ask first: someone
            // who just switched it on can probably answer.
            val next = store.update(timer.reportUuid) {
                if (it.status == CheckInStatus.ARMED) it.copy(raiseAtMs = now + CheckInTimer.GRACE_MS) else it
            }
            if (next?.status != CheckInStatus.ARMED) return
            alerts.showDue(next)
            alerts.setAlarm(next.raiseAtMs)
        }
    }

    fun resumeInBackground() {
        scope.launch {
            try {
                resume()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BleMeshLog.e("CHECK_IN_RESUME_FAILED", error = e)
            }
        }
    }

    private suspend fun raise(timer: CheckInTimer) = raiseMutex.withLock {
        // It may have been checked in on another phone. Not waited for long.
        withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { syncMutex.withLock { lookUp() } }
        val claimed = store.update(timer.reportUuid) {
            if (it.status == CheckInStatus.ARMED) it.copy(status = CheckInStatus.RAISING) else it
        }
        if (claimed?.status != CheckInStatus.RAISING) return@withLock
        // Tries again if the app is stopped or fails before the SOS is stored.
        alerts.setAlarm(clock() + RAISE_RETRY_MS)

        val currentUser = userId()
        val message = when {
            currentUser == claimed.userId -> sendSos(claimed)
            // Sending from here would file it under the wrong person, and the server has it.
            claimed.isServerProtected -> "You did not check in, so the server is sending your SOS."
            currentUser != null -> sendSos(claimed)
            else -> {
                sendSos(claimed)
                "You did not check in, but this phone is signed out. Sign in to send your SOS."
            }
        }
        store.update(claimed.reportUuid) { it.copy(status = CheckInStatus.RAISED) }
        alerts.cancelAlarm()
        alerts.showRaised(message)
    }

    private suspend fun refreshPosition(reportUuid: String) {
        val fix = try {
            findLocation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        val latitude = fix.latitude ?: return
        val longitude = fix.longitude ?: return
        val observed = minOf(fix.timestampMillis ?: return, clock())
        store.update(reportUuid) {
            if (it.status != CheckInStatus.ARMED || (it.locationAtMs ?: 0L) >= observed) it
            else it.copy(
                latitude = latitude, longitude = longitude,
                accuracyMeters = fix.accuracyMeters, locationAtMs = observed
            )
        }
    }

    private suspend fun syncOrRetry() {
        if (!sync()) alerts.retrySyncWhenOnline()
    }

    /** Brings the server up to date. Returns false if there is something left to tell it. */
    suspend fun sync(): Boolean = syncMutex.withLock {
        repeat(MAX_SYNC_STEPS) {
            val current = store.timer.value
            if (current != null && current.userId != userId()) return@withLock true
            if (current == null && userId() == null) return@withLock true
            if (!mayUseInternet()) return@withLock current == null || !needsServer(current)
            try {
                if (!syncStep(current)) return@withLock true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BleMeshLog.w("CHECK_IN_SYNC_FAILED", "errorType" to e::class.java.simpleName)
                return@withLock current == null || !needsServer(current)
            }
        }
        false
    }

    private fun needsServer(timer: CheckInTimer): Boolean = when (timer.status) {
        CheckInStatus.CHECKED_IN -> true
        CheckInStatus.ARMED -> !timer.serverRefused &&
            (timer.serverDueAtMs != timer.dueAtMs || hasNewPosition(timer))
        else -> false
    }

    private fun hasNewPosition(timer: CheckInTimer): Boolean =
        timer.locationAtMs != null && timer.locationAtMs > (timer.serverLocationAtMs ?: 0L)

    /** Makes at most one request. Returns whether another step may be needed. */
    private suspend fun syncStep(current: CheckInTimer?): Boolean {
        if (current == null || !needsServer(current)) {
            lookUp()
            return false
        }
        val uuid = current.reportUuid
        if (current.status == CheckInStatus.CHECKED_IN) {
            apply(uuid, api.checkIn(uuid), sent = current)
        } else if (current.serverDueAtMs == null) {
            store.update(uuid) { it.copy(serverMayHold = true) }
            apply(uuid, api.arm(current.toArmRequest()), sent = current)
        } else if (current.serverDueAtMs != current.dueAtMs) {
            apply(uuid, api.extend(uuid, ExtendCheckInDto(isoTime(current.dueAtMs))), sent = current)
        } else {
            apply(uuid, api.updateLocation(uuid, current.toPosition()), sent = current)
        }
        return true
    }

    /** Reads the server's timer: whether it is running, and one set before AGAP was reinstalled. */
    private suspend fun lookUp() {
        if (userId() == null || !mayUseInternet()) return
        val current = store.timer.value
        if (current?.status == CheckInStatus.RAISED) return
        val reply = try {
            api.latest().takeIf { it.isSuccessful }?.body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        val server = reply.timer ?: return
        if (current == null) {
            if (server.status == "ARMED") adopt(server, reply.serverTimer.running)
        } else if (server.reportUuid == current.reportUuid) {
            merge(current.reportUuid, server, reply.serverTimer.running)
        }
    }

    private suspend fun adopt(server: CheckInTimerDto, running: Boolean) {
        val timer = server.toLocal(userId(), running)
        store.set(timer)
        // The server may have been down, so this one can be long overdue.
        if (clock() < timer.raiseAtMs) alerts.setAlarm(timer.nextAlarmAt(clock()))
        else {
            val asked = timer.copy(raiseAtMs = clock() + CheckInTimer.GRACE_MS)
            store.set(asked)
            alerts.showDue(asked)
            alerts.setAlarm(asked.raiseAtMs)
        }
    }

    private suspend fun apply(uuid: String, response: Response<CheckInReplyDto>, sent: CheckInTimer) {
        val code = response.code()
        val reply = if (response.isSuccessful) response.body() else parseError(response)
        when {
            code == 401 || code == 429 || code >= 500 -> error("Server not ready: $code")

            code == 409 && reply?.code == "TIMER_ACTIVE" && reply.timer != null -> {
                store.update(uuid) { null }
                adopt(reply.timer, reply.serverTimer.running)
            }

            reply?.timer != null && reply.timer.reportUuid == uuid ->
                merge(uuid, reply.timer, reply.serverTimer.running)

            // 404 on a check-in: the server never had it, so there is nothing left to stop.
            sent.status == CheckInStatus.CHECKED_IN && code == 404 -> store.update(uuid) { null }
            sent.status == CheckInStatus.CHECKED_IN -> error("Check-in was not accepted: $code")
            else -> {
                BleMeshLog.w("CHECK_IN_TIMER_REFUSED", "code" to code, "reason" to reply?.code)
                store.update(uuid) { if (it.dueAtMs == sent.dueAtMs) it.copy(serverRefused = true) else it }
            }
        }
    }

    private fun merge(uuid: String, server: CheckInTimerDto, running: Boolean) {
        if (store.timer.value?.reportUuid != uuid) return
        var sosSentByServer = false
        val next = store.update(uuid) { local ->
            when (server.status) {
                "RAISED" -> when (local.status) {
                    // This phone sends its own copy too, which starts location sharing.
                    CheckInStatus.ARMED -> local.copy(status = CheckInStatus.RAISING)
                    CheckInStatus.CHECKED_IN -> {
                        sosSentByServer = true
                        local.copy(status = CheckInStatus.RAISED)
                    }
                    else -> local
                }

                "CHECKED_IN", "CANCELLED" ->
                    if (local.status == CheckInStatus.ARMED || local.status == CheckInStatus.CHECKED_IN) null else local

                else -> local.copy(
                    serverMayHold = true,
                    serverDueAtMs = parseTime(server.dueAt),
                    serverLocationAtMs = server.locationObservedAt?.let(::parseTime) ?: local.serverLocationAtMs,
                    serverRunning = running
                )
            }
        }
        when {
            next == null -> {
                alerts.cancelAlarm()
                alerts.clearNotification()
            }
            sosSentByServer -> alerts.showRaised(
                "The SOS had already been sent before your check-in arrived. Responders have not been told you are safe."
            )
            next.status == CheckInStatus.RAISING -> alerts.setAlarm(clock())
        }
    }

    private fun parseError(response: Response<CheckInReplyDto>): CheckInReplyDto? = try {
        response.errorBody()?.string()?.let { errorJson.decodeFromString<CheckInReplyDto>(it) }
    } catch (e: IllegalArgumentException) {
        null
    }

    companion object {
        private const val LOCATION_TIMEOUT_MS = 5_000L
        private const val LOOKUP_TIMEOUT_MS = 5_000L
        private const val RAISE_RETRY_MS = 2 * 60_000L
        private const val MAX_SYNC_STEPS = 5

        /** Past this, the alarm did not run because the phone was off, not because it was late. */
        private const val LATE_ALARM_MS = 2 * 60_000L
    }
}

private fun isoTime(timeMs: Long): String = Instant.ofEpochMilli(timeMs).toString()

private fun parseTime(value: String): Long = OffsetDateTime.parse(value).toInstant().toEpochMilli()

private fun CheckInTimer.toArmRequest() = ArmCheckInDto(
    reportUuid = reportUuid,
    transportToken = transportToken,
    emergencyType = emergencyType,
    dueAt = isoTime(dueAtMs),
    note = note,
    latitude = latitude,
    longitude = longitude,
    gpsAccuracyMeters = accuracyMeters,
    locationObservedAt = locationAtMs?.let(::isoTime)
)

private fun CheckInTimer.toPosition() = CheckInPositionDto(
    latitude = checkNotNull(latitude),
    longitude = checkNotNull(longitude),
    gpsAccuracyMeters = accuracyMeters,
    locationObservedAt = locationAtMs?.let(::isoTime)
)

private fun CheckInTimerDto.toLocal(userId: Long?, running: Boolean): CheckInTimer {
    val due = parseTime(dueAt)
    val observed = locationObservedAt?.let(::parseTime)
    return CheckInTimer(
        reportUuid = reportUuid,
        transportToken = transportToken,
        emergencyType = emergencyType,
        note = note.orEmpty(),
        dueAtMs = due,
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = gpsAccuracyMeters,
        locationAtMs = observed,
        userId = userId,
        serverMayHold = true,
        serverDueAtMs = due,
        serverLocationAtMs = observed,
        serverRunning = running
    )
}
