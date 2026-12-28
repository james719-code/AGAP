package com.travelingsalesman.agap.core.bluetooth

import java.util.concurrent.atomic.AtomicBoolean

/** One native start request, including the interval before its success callback. */
internal class RadioStartGate {
    private val requested = AtomicBoolean(false)
    fun tryStart(): Boolean = requested.compareAndSet(false, true)
    fun markRunning() { requested.set(true) }
    fun stopped() { requested.set(false) }
}

/** Keeps queue ownership through durable ACK bookkeeping, including service restarts. */
internal class RelayTransferGate {
    class Lease internal constructor(val attemptId: Long) {
        val trace = RelayTransferTrace()
    }
    private var nextId = 0L
    private var current: Lease? = null
    private var persisting = false

    @Synchronized fun tryAcquire(): Lease? {
        if (current != null) return null
        return Lease(++nextId).also { current = it }
    }

    @Synchronized fun isCurrent(lease: Lease): Boolean = current === lease

    @Synchronized fun beginPersistence(lease: Lease): Boolean {
        if (current !== lease || persisting) return false
        persisting = true
        return true
    }

    @Synchronized fun release(lease: Lease) {
        if (current !== lease) return
        current = null
        persisting = false
    }

    @Synchronized fun cancelSending() {
        // A remote ACK is not finished until its delivery event and queue update commit.
        if (!persisting) current = null
    }
}

internal fun isRelayPeerEligible(peerId: String, excludedPeerIds: Set<String>, cooldownUntilMs: Long, nowMs: Long): Boolean =
    peerId !in excludedPeerIds && cooldownUntilMs <= nowMs

/**
 * Decides which neighbours get a packet next.
 *
 * A phone that already holds a packet confirms a second copy too. If one hand-off were enough, linked
 * phones would pass a packet round until it came back to one that had it. A responder or bridge beside
 * the group would never get an SOS, and the person who sent it would never get the reply. So each
 * neighbour is given a packet once, until it expires.
 *
 * This is kept in memory only. After a restart a neighbour may get one repeat, which it ignores.
 */
internal class RelaySpread {
    /** [isRetry] is true when everyone in range who still needs the packet has failed to take it before. */
    class Turn(val peerIds: Set<String>, val isRetry: Boolean)

    private class Failure(val count: Int, val atMs: Long)

    private class Progress {
        /** The neighbour that sent the packet here, so it has it already. */
        var source: String? = null
        val reached = HashSet<String>()
        val failures = HashMap<String, Failure>()

        /** Tries since the first neighbour took the packet. */
        var tries = 0
        var lastTryMs = 0L

        fun countTry(nowMs: Long) {
            tries++
            lastTryMs = nowMs
        }
    }

    /** Ordered by last use, so packets that have left the queue are the first to be forgotten. */
    private val progressByPacket = object : LinkedHashMap<String, Progress>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Progress>): Boolean =
            size > MAX_PACKETS
    }

    /**
     * Which of the [candidates] in range may be sent the packet now: those not tried yet, or else the
     * one that failed longest ago. Null when none of them needs it, or it is too soon for another try.
     */
    @Synchronized
    fun nextTurn(packetKey: String, candidates: Set<String>, nowMs: Long): Turn? {
        val progress = progressByPacket[packetKey] ?: Progress()
        if (progress.tries >= QUICK_TRIES && nowMs - progress.lastTryMs < LATER_TRY_PAUSE_MS) return null

        val missing = candidates - progress.reached - setOfNotNull(progress.source)
        val untried = missing - progress.failures.keys
        if (untried.isNotEmpty()) return Turn(untried, isRetry = false)

        val nobodyHasIt = progress.reached.isEmpty()
        return missing
            .map { peerId -> peerId to progress.failures.getValue(peerId) }
            .filter { (_, failure) -> nowMs - failure.atMs >= retryPauseMs(failure.count, nobodyHasIt) }
            .minByOrNull { (_, failure) -> failure.atMs }
            ?.let { (peerId, _) -> Turn(setOf(peerId), isRetry = true) }
    }

    /**
     * The packet came from this neighbour, so it is not sent back there. This goes by packet, not by
     * token: a reply shares the token of the SOS it answers, and the phone that SOS came from is the
     * one waiting for the reply.
     */
    @Synchronized
    fun recordSource(packetKey: String, peerId: String) {
        progressByPacket.getOrPut(packetKey) { Progress() }.source = peerId
    }

    /** The neighbour confirmed that it holds the packet. */
    @Synchronized
    fun recordReached(packetKey: String, peerId: String, nowMs: Long) {
        val progress = progressByPacket.getOrPut(packetKey) { Progress() }
        progress.reached += peerId
        progress.failures -= peerId
        progress.countTry(nowMs)
    }

    @Synchronized
    fun recordFailed(packetKey: String, peerId: String, nowMs: Long) {
        val progress = progressByPacket.getOrPut(packetKey) { Progress() }
        val earlier = progress.failures[peerId]?.count ?: 0
        progress.failures[peerId] = Failure(count = earlier + 1, atMs = nowMs)
        // While nobody has the packet, a bad start must not use up the quick tries.
        if (progress.reached.isNotEmpty()) progress.countTry(nowMs)
    }

    companion object {
        /**
         * Tries made straight away. Up to four phones are linked through Nearby and they go first, so
         * this leaves turns for neighbours only reachable over plain Bluetooth, such as a bridge.
         */
        const val QUICK_TRIES = 6

        /** After those, one at a time: a late arrival still gets the packet, and a crowd does not fill the air. */
        const val LATER_TRY_PAUSE_MS = 30_000L

        private const val FIRST_RETRY_PAUSE_MS = 1_000L
        private const val MAX_PACKETS = 500

        /**
         * One second after a neighbour's first failure, then twice as long each time: up to 5 minutes,
         * but only 5 seconds while nobody has the packet, because that neighbour may be walking past.
         */
        fun retryPauseMs(failures: Int, nobodyHasIt: Boolean): Long =
            (FIRST_RETRY_PAUSE_MS shl (failures - 1).coerceIn(0, 10))
                .coerceAtMost(if (nobodyHasIt) 5_000L else 5 * 60_000L)
    }
}

internal fun needsGattMtuExchange(payloadBytes: Int): Boolean = payloadBytes > 20

internal class RelayTransferTrace(private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    data class Timing(val stage: String, val previousStage: String, val elapsedMs: Long, val previousStageMs: Long)
    private val startedAt = clockMs()
    private var stage = "SELECTING"
    private var stageStartedAt = startedAt

    @Synchronized fun advance(nextStage: String): Timing {
        val now = clockMs()
        val timing = Timing(nextStage, stage, (now - startedAt).coerceAtLeast(0), (now - stageStartedAt).coerceAtLeast(0))
        stage = nextStage
        stageStartedAt = now
        return timing
    }
}
