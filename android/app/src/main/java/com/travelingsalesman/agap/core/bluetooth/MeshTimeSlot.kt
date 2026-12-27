package com.travelingsalesman.agap.core.bluetooth

/**
 * The packet's 16-bit creation time: minutes since the Unix epoch, modulo 65536.
 * Comparisons are signed so they stay correct when the counter wraps.
 */
internal object MeshTimeSlot {
    private const val MINUTE_MS = 60_000L

    /** Phones offline for a while drift; a sender slightly ahead must not look expired. */
    const val MAX_CLOCK_AHEAD_MINUTES = 15

    fun current(nowMs: Long = System.currentTimeMillis()): Int = ((nowMs / MINUTE_MS) and 0xFFFF).toInt()

    /** Negative when the sender's clock is ahead of this phone. */
    fun ageMinutes(slot: Int, nowMs: Long): Int = (current(nowMs) - slot).toShort().toInt()

    fun isNewer(slot: Int, than: Int): Boolean = (slot - than).toShort() > 0

    fun isExpired(slot: Int, maxAgeMinutes: Int, nowMs: Long): Boolean {
        if (slot == 0) return false
        return ageMinutes(slot, nowMs) !in -MAX_CLOCK_AHEAD_MINUTES..maxAgeMinutes
    }

    /** Start of the minute in which the packet was created, never in the future. */
    fun createdAtMs(slot: Int, nowMs: Long): Long {
        if (slot == 0) return nowMs
        return (nowMs / MINUTE_MS - ageMinutes(slot, nowMs).coerceAtLeast(0)) * MINUTE_MS
    }
}
