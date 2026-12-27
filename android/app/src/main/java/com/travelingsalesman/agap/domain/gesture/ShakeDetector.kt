package com.travelingsalesman.agap.domain.gesture

import kotlin.math.max
import kotlin.math.sqrt

/** How hard each movement of a shake must be, in m/s² after gravity is removed. */
enum class ShakeSensitivity(val movementThreshold: Double) {
    NORMAL(20.0),
    FIRM(27.0)
}

/**
 * Recognises a deliberate shake: strong movements that reverse direction several
 * times in a few seconds. It only reports the pattern; it never sends anything.
 *
 * Timestamps are monotonic milliseconds and must share one clock across all
 * functions, for example `SensorEvent.timestamp / 1_000_000`. Not thread-safe.
 */
class ShakeDetector(private val sensitivity: ShakeSensitivity = ShakeSensitivity.NORMAL) {

    private var lastSampleMs: Long? = null

    private var gravityX = 0.0
    private var gravityY = 0.0
    private var gravityZ = 0.0

    // The strong movement in progress, with the direction it had at its peak.
    private var movementStartMs: Long? = null
    private var movementX = 0.0
    private var movementY = 0.0
    private var movementZ = 0.0
    private var movementPeak = 0.0

    private val reversalTimesMs = ArrayDeque<Long>()

    private var calmSinceMs: Long? = null
    private var calmRequiredAfterMs: Long? = null
    private var cooldownUntilMs: Long? = null

    /** Returns true once, on the sample that completes a shake. */
    fun onSample(x: Float, y: Float, z: Float, timestampMs: Long): Boolean {
        if (!isPlausible(x) || !isPlausible(y) || !isPlausible(z)) return false

        val previousMs = lastSampleMs
        if (previousMs != null && timestampMs <= previousMs) return false
        lastSampleMs = timestampMs

        if (previousMs == null || timestampMs - previousMs > MAX_SAMPLE_GAP_MS) {
            // Movement during a gap is unknown, so it proves neither a shake nor calm.
            gravityX = x.toDouble()
            gravityY = y.toDouble()
            gravityZ = z.toDouble()
            clearPattern()
            calmSinceMs = null
        } else {
            val elapsedMs = (timestampMs - previousMs).toDouble()
            val weight = elapsedMs / (GRAVITY_TIME_CONSTANT_MS + elapsedMs)
            gravityX += weight * (x - gravityX)
            gravityY += weight * (y - gravityY)
            gravityZ += weight * (z - gravityZ)
        }

        val linearX = x - gravityX
        val linearY = y - gravityY
        val linearZ = z - gravityZ
        val magnitude = sqrt(linearX * linearX + linearY * linearY + linearZ * linearZ)

        if (magnitude > CALM_THRESHOLD) {
            calmSinceMs = null
        } else if (calmSinceMs == null) {
            calmSinceMs = timestampMs
        }

        if (isBlocked(timestampMs)) {
            clearPattern()
            return false
        }
        if (magnitude < sensitivity.movementThreshold) return false

        trackMovement(linearX, linearY, linearZ, magnitude, timestampMs)
        if (reversalTimesMs.size < REQUIRED_REVERSALS) return false

        clearPattern()
        // One long shake must not count twice, even before the caller reports the buzz.
        calmRequiredAfterMs = timestampMs
        return true
    }

    /**
     * Ignores shakes until [CALM_DURATION_MS] of calmer movement has passed after
     * [timestampMs]. Call it after a detection with the time the buzz ended; the
     * time may be in the future.
     */
    fun requireCalmAfter(timestampMs: Long) {
        calmRequiredAfterMs = timestampMs
        clearPattern()
    }

    /** Ignores shakes for [COOLDOWN_MS]. The next one is then a first shake again. */
    fun startCooldown(timestampMs: Long) {
        cooldownUntilMs = timestampMs + COOLDOWN_MS
        calmRequiredAfterMs = null
        clearPattern()
    }

    /** Forgets everything, including a running cooldown. */
    fun reset() {
        lastSampleMs = null
        calmSinceMs = null
        calmRequiredAfterMs = null
        cooldownUntilMs = null
        clearPattern()
    }

    private fun isBlocked(nowMs: Long): Boolean {
        cooldownUntilMs?.let { until ->
            if (nowMs < until) return true
            cooldownUntilMs = null
        }
        calmRequiredAfterMs?.let { after ->
            val calmSince = calmSinceMs ?: return true
            if (nowMs - max(calmSince, after) < CALM_DURATION_MS) return true
            calmRequiredAfterMs = null
        }
        return false
    }

    private fun trackMovement(x: Double, y: Double, z: Double, magnitude: Double, nowMs: Long) {
        val startMs = movementStartMs
        if (startMs == null || nowMs - startMs > MAX_REVERSAL_INTERVAL_MS) {
            reversalTimesMs.clear()
            startMovement(x, y, z, magnitude, nowMs)
            return
        }

        val alignment =
            (x * movementX + y * movementY + z * movementZ) / (magnitude * movementPeak)
        if (alignment > -REVERSAL_ALIGNMENT) {
            if (alignment > REVERSAL_ALIGNMENT && magnitude > movementPeak) {
                setMovementDirection(x, y, z, magnitude)
            }
            return
        }

        // Faster reversals are impact ringing or engine vibration: follow them, don't count them.
        if (nowMs - startMs >= MIN_REVERSAL_INTERVAL_MS) {
            reversalTimesMs.addLast(nowMs)
            while (nowMs - reversalTimesMs.first() > PATTERN_WINDOW_MS) {
                reversalTimesMs.removeFirst()
            }
        }
        startMovement(x, y, z, magnitude, nowMs)
    }

    private fun startMovement(x: Double, y: Double, z: Double, magnitude: Double, nowMs: Long) {
        movementStartMs = nowMs
        setMovementDirection(x, y, z, magnitude)
    }

    private fun setMovementDirection(x: Double, y: Double, z: Double, magnitude: Double) {
        movementX = x
        movementY = y
        movementZ = z
        movementPeak = magnitude
    }

    private fun clearPattern() {
        movementStartMs = null
        reversalTimesMs.clear()
    }

    // Also false for NaN and infinity. One absurd value would spoil the gravity estimate.
    private fun isPlausible(value: Float): Boolean = value in -MAX_PLAUSIBLE..MAX_PLAUSIBLE

    companion object {
        // Starting guesses, like the ShakeSensitivity thresholds. Tune them from recordings.
        const val REQUIRED_REVERSALS = 5
        const val PATTERN_WINDOW_MS = 3_000L
        const val MIN_REVERSAL_INTERVAL_MS = 80L
        const val MAX_REVERSAL_INTERVAL_MS = 600L
        const val CALM_DURATION_MS = 1_000L
        const val COOLDOWN_MS = 30_000L

        /** Movement in m/s² that still counts as calmer. Ordinary walking should stay below it. */
        const val CALM_THRESHOLD = 12.0

        /** Cosine of the angle between two movements, so 0.5 means within 60° of opposite. */
        private const val REVERSAL_ALIGNMENT = 0.5
        private const val GRAVITY_TIME_CONSTANT_MS = 500.0
        private const val MAX_SAMPLE_GAP_MS = 400L
        private const val MAX_PLAUSIBLE = 1_000f
    }
}
