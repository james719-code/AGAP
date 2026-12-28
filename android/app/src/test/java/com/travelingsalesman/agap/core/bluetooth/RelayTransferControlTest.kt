package com.travelingsalesman.agap.core.bluetooth

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class RelayTransferControlTest {
    @Test fun simultaneousStartsReserveOneRadioOperationUntilStopped() {
        val gate = RadioStartGate()
        val executor = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val winners = AtomicInteger()
        try {
            val requests = (1..32).map { executor.submit { start.await(); if (gate.tryStart()) winners.incrementAndGet() } }
            start.countDown()
            requests.forEach { it.get(3, TimeUnit.SECONDS) }
            assertEquals(1, winners.get())
            gate.markRunning()
            assertFalse(gate.tryStart())
            gate.stopped()
            assertTrue(gate.tryStart())
        } finally { executor.shutdownNow() }
    }

    @Test fun acknowledgedPacketCannotBeSentAgainWhileDatabaseWriteIsPending() {
        val gate = RelayTransferGate()
        val sending = gate.tryAcquire()!!
        assertTrue(gate.beginPersistence(sending))
        assertNull(gate.tryAcquire())
        // Service stop/resume must not reopen the queue before persistence finishes.
        gate.cancelSending()
        assertNull(gate.tryAcquire())
        gate.release(sending)
        assertNotNull(gate.tryAcquire())
    }

    @Test fun lateCompletionCannotReleaseANewerAttemptForTheSameQueueEntry() {
        val gate = RelayTransferGate()
        val old = gate.tryAcquire()!!
        gate.cancelSending()
        val replacement = gate.tryAcquire()!!
        assertFalse(gate.beginPersistence(old))
        gate.release(old)
        assertTrue(gate.isCurrent(replacement))
        assertNull(gate.tryAcquire())
        gate.release(replacement)
        assertNotNull(gate.tryAcquire())
    }

    @Test fun duplicateAcknowledgementCannotStartASecondDatabaseCommit() {
        val gate = RelayTransferGate()
        val lease = gate.tryAcquire()!!
        assertTrue(gate.beginPersistence(lease))
        assertFalse(gate.beginPersistence(lease))
    }

    @Test fun packetIsNotSentBackToItsSourceButAReplyCanGoToThePhoneThatSentTheSos() {
        val spread = RelaySpread()
        val inRange = setOf("citizen", "responder")
        spread.recordSource("sos", "citizen")
        spread.recordSource("reply", "responder")

        assertEquals(setOf("responder"), spread.nextTurn("sos", inRange, 0L)!!.peerIds)
        assertEquals(setOf("citizen"), spread.nextTurn("reply", inRange, 0L)!!.peerIds)
        assertEquals("Written on this phone", inRange, spread.nextTurn("own reply", inRange, 0L)!!.peerIds)
    }

    @Test fun announcementsExcludeSourceAndEveryPreviouslyDeliveredPeer() {
        val excluded = setOf("origin", "delivered-a", "delivered-b")
        assertFalse(isRelayPeerEligible("origin", excluded, 0, 1000))
        assertFalse(isRelayPeerEligible("delivered-a", excluded, 0, 1000))
        assertFalse(isRelayPeerEligible("delivered-b", excluded, 0, 1000))
        assertTrue(isRelayPeerEligible("new-peer", excluded, 0, 1000))
        assertFalse(isRelayPeerEligible("new-peer", excluded, 1001, 1000))
        assertTrue(isRelayPeerEligible("new-peer", excluded, 1000, 1000))
    }

    @Test fun everyNeighbourGetsOneCopyAndSoDoesOneThatArrivesLater() {
        val spread = RelaySpread()
        val group = setOf("a", "b")
        assertEquals(group, spread.nextTurn("sos", group, 0L)!!.peerIds)

        spread.recordReached("sos", "a", 0L)
        assertEquals(setOf("b"), spread.nextTurn("sos", group, 0L)!!.peerIds)
        spread.recordReached("sos", "b", 0L)

        assertNull(spread.nextTurn("sos", group, 60_000L))
        assertEquals(setOf("rescuer"), spread.nextTurn("sos", group + "rescuer", 60_000L)!!.peerIds)
        assertEquals("A newer position starts over", group, spread.nextTurn("newer sos", group, 60_000L)!!.peerIds)
    }

    @Test fun crowdGetsAFewCopiesAtOnceAndThenOneAtATime() {
        val spread = RelaySpread()
        val crowd = (1..20).map { "phone $it" }.toSet()
        crowd.take(RelaySpread.QUICK_TRIES).forEach { spread.recordReached("sos", it, 1_000L) }

        assertNull(spread.nextTurn("sos", crowd, 1_000L + RelaySpread.LATER_TRY_PAUSE_MS - 1))
        val next = spread.nextTurn("sos", crowd, 1_000L + RelaySpread.LATER_TRY_PAUSE_MS)!!
        assertEquals(20 - RelaySpread.QUICK_TRIES, next.peerIds.size)
    }

    @Test fun neighbourThatFailedIsTriedAgainAfterTheOthers() {
        val spread = RelaySpread()
        val inRange = setOf("weak", "weaker", "new")
        spread.recordFailed("sos", "weak", 0L)
        spread.recordFailed("sos", "weaker", 500L)

        val first = spread.nextTurn("sos", inRange, 10_000L)!!
        assertEquals(setOf("new"), first.peerIds)
        assertFalse(first.isRetry)

        spread.recordReached("sos", "new", 10_000L)
        val second = spread.nextTurn("sos", inRange, 10_000L)!!
        assertEquals("The one that has waited longest", setOf("weak"), second.peerIds)
        assertTrue(second.isRetry)
    }

    @Test fun retriesSlowDownButStayQuickWhileNobodyHasThePacket() {
        assertEquals(
            listOf(1_000L, 2_000L, 4_000L, 5_000L, 5_000L),
            (1..5).map { RelaySpread.retryPauseMs(it, nobodyHasIt = true) }
        )
        assertEquals(
            listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L),
            (1..5).map { RelaySpread.retryPauseMs(it, nobodyHasIt = false) }
        )
        assertEquals(5 * 60_000L, RelaySpread.retryPauseMs(1_000, nobodyHasIt = false))
    }

    @Test fun failuresBeforeTheFirstHandOffDoNotUseUpTheQuickTries() {
        val spread = RelaySpread()
        repeat(RelaySpread.QUICK_TRIES) { spread.recordFailed("sos", "weak", 0L) }
        spread.recordReached("sos", "a", 0L)

        assertEquals(setOf("b"), spread.nextTurn("sos", setOf("a", "b"), 0L)!!.peerIds)
    }

    @Test fun compactResponsesSkipMtuExchangeButLargerFramesKeepIt() {
        assertFalse(needsGattMtuExchange(BleMeshPacketCodec.RESPONSE_PACKET_LENGTH))
        assertFalse(needsGattMtuExchange(20))
        assertTrue(needsGattMtuExchange(BleMeshPacketCodec.EMERGENCY_PACKET_LENGTH))
        assertTrue(needsGattMtuExchange(54))
    }

    @Test fun traceReportsEachStageAndTotalTimeUsingAMonotonicClock() {
        var time = 1000L
        val trace = RelayTransferTrace { time }
        time += 30
        assertEquals(RelayTransferTrace.Timing("CONNECTING", "SELECTING", 30, 30), trace.advance("CONNECTING"))
        time += 120
        assertEquals(RelayTransferTrace.Timing("DISCOVERING", "CONNECTING", 150, 120), trace.advance("DISCOVERING"))
        time += 40
        assertEquals(190L, trace.advance("ACKNOWLEDGED").elapsedMs)
    }
}
