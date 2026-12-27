package com.travelingsalesman.agap.core.checkin

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

enum class CheckInStatus {
    ARMED,

    /** The deadline passed and the SOS is being sent. Checking in is no longer possible. */
    RAISING,
    RAISED,

    /** Checked in on this phone, but the server has not confirmed it yet. */
    CHECKED_IN
}

/** This phone's check-in timer. Times are wall-clock milliseconds, so they survive a restart. */
@Serializable
data class CheckInTimer(
    /** Created when the timer is set. The server's SOS uses the same ones, so both make one incident. */
    val reportUuid: String,
    val transportToken: String,
    val emergencyType: String,
    val note: String = "",
    val dueAtMs: Long,
    /** When the SOS goes out, after the grace period. */
    val raiseAtMs: Long = dueAtMs + GRACE_MS,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val locationAtMs: Long? = null,
    val userId: Long? = null,
    val status: CheckInStatus = CheckInStatus.ARMED,
    /** True from the first attempt to set it on the server, because a lost reply proves nothing. */
    val serverMayHold: Boolean = false,
    /** The due time the server last confirmed. */
    val serverDueAtMs: Long? = null,
    val serverLocationAtMs: Long? = null,
    /** The server said its timer worker is running. */
    val serverRunning: Boolean = false,
    /** The server turned down the current due time. Cleared when the time changes. */
    val serverRefused: Boolean = false
) {
    /** Only then may the app say that help is sent even if this phone is off. */
    val isServerProtected: Boolean
        get() = serverRunning && serverDueAtMs == dueAtMs

    /** The phone still has something to do for this timer: remind, or send the SOS. */
    val isRunning: Boolean
        get() = status == CheckInStatus.ARMED || status == CheckInStatus.RAISING

    fun nextAlarmAt(nowMs: Long): Long =
        listOf(dueAtMs - REMINDER_MS, dueAtMs, raiseAtMs).firstOrNull { it > nowMs } ?: raiseAtMs

    fun extendedTo(newDueAtMs: Long): CheckInTimer =
        copy(dueAtMs = newDueAtMs, raiseAtMs = newDueAtMs + GRACE_MS, serverRefused = false)

    companion object {
        const val GRACE_MS = 5 * 60_000L
        const val REMINDER_MS = 5 * 60_000L
        const val MAX_AHEAD_MS = 24 * 60 * 60_000L

        /** Leaves room for the reminder before the due time. */
        const val MIN_AHEAD_MS = 10 * 60_000L
        const val MAX_NOTE_LENGTH = 500
    }
}

/** Dispatchers' screens recognise a missed check-in by how this starts. */
internal fun missedCheckInDescription(timer: CheckInTimer, positionAtMs: Long?): String = listOfNotNull(
    "Missed check-in. The person did not check in by ${philippineTime(timer.dueAtMs)}.",
    timer.note.takeIf { it.isNotBlank() }?.let { "Note: $it" },
    positionAtMs?.let { "Last position recorded ${philippineTime(it)}." } ?: "No position was available."
).joinToString(" ")

private fun philippineTime(timeMs: Long): String =
    PHILIPPINE_FORMAT.format(Instant.ofEpochMilli(timeMs)) + " (Philippine time)"

private val PHILIPPINE_FORMAT =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US).withZone(ZoneId.of("Asia/Manila"))
