package com.travelingsalesman.agap.location

import com.travelingsalesman.agap.core.routing.haversineMeters
import kotlin.math.hypot

/** What this phone has seen of one incident's movement. Times use the elapsed-realtime clock. */
data class IncidentMotion(
    /**
     * When this phone saw the current position replace another. Null for the first position
     * seen, which may have been stored for hours.
     */
    val positionChangedAtMs: Long?,
    /** Direction of travel when that change was seen, or null without clear movement. */
    val bearingDegrees: Double?
) {
    /** The direction of travel, unless it is too old to describe where the person is heading. */
    fun recentBearing(nowMs: Long): Double? = bearingDegrees?.takeIf {
        positionChangedAtMs != null &&
            nowMs - positionChangedAtMs <= MovementTracker.DIRECTION_STALE_AFTER_MS
    }
}

/**
 * Works out which way each person is moving from their last few positions, in memory only.
 *
 * Incidents carry the time of the SOS but not of the position, so this uses the time the
 * phone saw each position. Callers must pass valid coordinates. Not thread-safe.
 */
internal class MovementTracker {
    private data class Sample(
        val latitude: Double,
        val longitude: Double,
        val accuracyMeters: Double,
        val seenAtMs: Long,
        val isTimeKnown: Boolean
    )

    /** Oldest sample first. An empty history is an incident known to have had no position. */
    private val histories = LinkedHashMap<String, ArrayDeque<Sample>>()

    /** Notes an incident without a position, so that its first one counts as a change. */
    fun observeMissing(incidentId: String) {
        if (incidentId !in histories) store(incidentId, ArrayDeque())
    }

    /** [accuracyMeters] of 0 means unknown. */
    fun observe(
        incidentId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Double,
        seenAtMs: Long
    ) {
        val history = histories[incidentId]
        if (history == null) {
            val first = Sample(latitude, longitude, accuracyMeters, seenAtMs, isTimeKnown = false)
            store(incidentId, ArrayDeque(listOf(first)))
            return
        }

        val sample = Sample(latitude, longitude, accuracyMeters, seenAtMs, isTimeKnown = true)
        val last = history.lastOrNull()
        when {
            last == null -> history.addLast(sample)

            seenAtMs < last.seenAtMs -> Unit

            last.isSamePlaceAs(sample) -> {
                // Some API responses omit the accuracy; keep the known one.
                if (accuracyMeters > 0.0) {
                    history[history.lastIndex] = last.copy(accuracyMeters = accuracyMeters)
                }
            }

            // Going back to an exact earlier position means the server and the mesh disagree
            // about which is newest, not that the person walked back to the centimetre.
            history.any { it.isSamePlaceAs(sample) } -> {
                history.clear()
                history.addLast(sample.copy(isTimeKnown = false))
            }

            else -> {
                // Thin out rapid updates so the few samples kept still span enough distance.
                val beforeLast = history.getOrNull(history.lastIndex - 1)
                if (beforeLast != null && last.seenAtMs - beforeLast.seenAtMs < MIN_SAMPLE_SPACING_MS) {
                    history[history.lastIndex] = sample
                } else {
                    history.addLast(sample)
                }
                if (history.size > MAX_SAMPLES) history.removeFirst()
            }
        }
    }

    fun motion(incidentId: String): IncidentMotion? {
        val history = histories[incidentId] ?: return null
        val newest = history.lastOrNull() ?: return null
        if (!newest.isTimeKnown) return IncidentMotion(null, null)

        // The latest position far enough away gives the most current direction.
        val origin = history.lastOrNull { earlier ->
            earlier !== newest &&
                earlier.isTimeKnown &&
                newest.seenAtMs - earlier.seenAtMs <= MOVEMENT_WINDOW_MS &&
                isClearMovement(earlier, newest)
        }
        return IncidentMotion(
            positionChangedAtMs = newest.seenAtMs,
            bearingDegrees = origin?.let {
                BearingMath.bearingDegrees(it.latitude, it.longitude, newest.latitude, newest.longitude)
            }
        )
    }

    /** Forgets incidents that are no longer listed. */
    fun retainOnly(incidentIds: Set<String>) {
        histories.keys.retainAll(incidentIds)
    }

    private fun store(incidentId: String, history: ArrayDeque<Sample>) {
        histories[incidentId] = history
        if (histories.size > MAX_INCIDENTS) histories.remove(histories.keys.first())
    }

    private fun isClearMovement(from: Sample, to: Sample): Boolean {
        val error = hypot(
            BearingMath.effectiveAccuracy(from.accuracyMeters),
            BearingMath.effectiveAccuracy(to.accuracyMeters)
        )
        return from.distanceTo(to) >= maxOf(MIN_MOVEMENT_METERS, error * ERROR_MULTIPLE)
    }

    private fun Sample.isSamePlaceAs(other: Sample): Boolean = distanceTo(other) < SAME_PLACE_METERS

    private fun Sample.distanceTo(other: Sample): Double =
        haversineMeters(latitude, longitude, other.latitude, other.longitude)

    companion object {
        /** Mesh positions are at least a minute apart and some are lost, so allow a few misses. */
        const val DIRECTION_STALE_AFTER_MS = 5 * 60_000L

        /** Older positions no longer say where the person is heading now. */
        const val MOVEMENT_WINDOW_MS = 5 * 60_000L

        const val MAX_SAMPLES = 12
        const val MAX_INCIDENTS = 400

        private const val MIN_SAMPLE_SPACING_MS = 30_000L
        private const val MIN_MOVEMENT_METERS = 20.0

        /** Reported accuracy covers only about two fixes in three, so ask for twice that. */
        private const val ERROR_MULTIPLE = 2.0

        /** Mesh packets round coordinates to about a centimetre. */
        private const val SAME_PLACE_METERS = 0.1
    }
}
