package com.travelingsalesman.agap.location

/**
 * What matters when comparing two position fixes. Times use the monotonic
 * elapsed-realtime clock, so a wrong phone clock cannot make an old fix look new.
 */
internal data class FixQuality(
    val elapsedRealtimeMs: Long,
    /** Null when the provider did not report an accuracy. */
    val accuracyMeters: Float?,
    val speedMps: Float? = null
)

/** Decides which fix best describes where the person is now. */
internal object LocationFixPolicy {
    /** A fix this accurate and recent can be sent without waiting for a better one. */
    const val TARGET_ACCURACY_METERS = 30f
    const val IMMEDIATE_MAX_AGE_MS = 10_000L

    /** Past this age the measured accuracy no longer describes the current position. */
    const val CURRENT_MAX_AGE_MS = 30_000L

    /** Past this age any newer fix is preferred, even a coarse one. */
    const val STALE_AFTER_MS = 120_000L

    private const val MIN_ASSUMED_SPEED_MPS = 3f
    private const val UNKNOWN_ACCURACY_METERS = 5_000f

    fun shouldReplace(current: FixQuality?, candidate: FixQuality): Boolean {
        if (current == null) return true
        val nowMs = maxOf(current.elapsedRealtimeMs, candidate.elapsedRealtimeMs)
        if (nowMs - current.elapsedRealtimeMs > STALE_AFTER_MS) return true
        if (nowMs - candidate.elapsedRealtimeMs > STALE_AFTER_MS) return false
        return uncertaintyMeters(candidate, nowMs) <= uncertaintyMeters(current, nowMs)
    }

    fun isImmediatelyUsable(fix: FixQuality, nowMs: Long): Boolean =
        fix.accuracyMeters != null &&
            fix.accuracyMeters <= TARGET_ACCURACY_METERS &&
            nowMs - fix.elapsedRealtimeMs <= IMMEDIATE_MAX_AGE_MS

    fun isCurrent(fix: FixQuality, nowMs: Long): Boolean =
        nowMs - fix.elapsedRealtimeMs <= CURRENT_MAX_AGE_MS

    /** Accuracy at the time of the fix plus how far the person may have moved since. */
    private fun uncertaintyMeters(fix: FixQuality, nowMs: Long): Float {
        val ageSeconds = (nowMs - fix.elapsedRealtimeMs) / 1_000f
        val speed = maxOf(MIN_ASSUMED_SPEED_MPS, fix.speedMps ?: 0f)
        return (fix.accuracyMeters ?: UNKNOWN_ACCURACY_METERS) + ageSeconds * speed
    }
}
