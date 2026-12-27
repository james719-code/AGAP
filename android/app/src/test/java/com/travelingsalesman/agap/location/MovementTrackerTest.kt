package com.travelingsalesman.agap.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MovementTrackerTest {
    private val tracker = MovementTracker()
    private val start = 1_000_000L
    private val minute = 60_000L

    /** Places the person [north] and [east] metres from a fixed point near the equator. */
    private fun see(
        north: Double,
        east: Double,
        atMs: Long,
        accuracy: Double = 5.0,
        id: String = ID
    ) = tracker.observe(
        incidentId = id,
        latitude = 1.0 + north / METERS_PER_DEGREE,
        longitude = 123.0 + east / METERS_PER_DEGREE,
        accuracyMeters = accuracy,
        seenAtMs = atMs
    )

    private fun direction(nowMs: Long, id: String = ID): String? =
        tracker.motion(id)?.recentBearing(nowMs)?.let(BearingMath::compassName)

    /** Starts from a known absence of position, so every later sample has a known time. */
    private fun startWithoutPosition() = tracker.observeMissing(ID)

    @Test
    fun clearMovementGivesADirection() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        see(60.0, 60.0, start + minute)

        assertEquals("northeast", direction(start + minute))
        assertEquals(start + minute, tracker.motion(ID)?.positionChangedAtMs)
    }

    @Test
    fun directionNearNorthDoesNotWrapWrongly() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        see(100.0, -5.0, start + minute)
        assertEquals("north", direction(start + minute))
    }

    @Test
    fun firstPositionHasNoKnownAgeAndIsNotAnOrigin() {
        see(0.0, 0.0, start)
        assertNull(tracker.motion(ID)?.positionChangedAtMs)

        see(100.0, 0.0, start + minute)
        assertEquals(start + minute, tracker.motion(ID)?.positionChangedAtMs)
        assertNull(direction(start + minute))

        see(200.0, 0.0, start + 2 * minute)
        assertEquals("north", direction(start + 2 * minute))
    }

    @Test
    fun jitterWhileStandingStillIsNotMovement() {
        startWithoutPosition()
        val offsets = listOf(0.0 to 0.0, 9.0 to -4.0, -6.0 to 7.0, 3.0 to 10.0, -8.0 to -5.0, 6.0 to 2.0)
        offsets.forEachIndexed { i, (north, east) ->
            val now = start + i * minute
            see(north, east, now, accuracy = 10.0)
            assertNull(direction(now))
        }
    }

    @Test
    fun unknownAccuracyNeedsMuchMoreMovement() {
        startWithoutPosition()
        see(0.0, 0.0, start, accuracy = 0.0)
        see(150.0, 0.0, start + minute, accuracy = 0.0)
        assertNull(direction(start + minute))

        see(400.0, 0.0, start + 2 * minute, accuracy = 0.0)
        assertEquals("north", direction(start + 2 * minute))
    }

    @Test
    fun missingAccuracyDoesNotReplaceAKnownOne() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        see(60.0, 0.0, start + minute)
        see(60.0, 0.0, start + minute + 1_000, accuracy = 0.0)

        assertEquals("north", direction(start + minute + 1_000))
        assertEquals(start + minute, tracker.motion(ID)?.positionChangedAtMs)
    }

    @Test
    fun oldDirectionIsRemoved() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        see(100.0, 0.0, start + minute)

        val limit = start + minute + MovementTracker.DIRECTION_STALE_AFTER_MS
        assertEquals("north", direction(limit))
        assertNull(direction(limit + 1))
        assertNotNull(tracker.motion(ID)?.positionChangedAtMs)
    }

    @Test
    fun positionsFarApartInTimeAreNotCompared() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        val later = start + MovementTracker.MOVEMENT_WINDOW_MS + 1
        see(500.0, 0.0, later)
        assertNull(direction(later))
    }

    @Test
    fun outOfOrderTimesAreIgnored() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        see(100.0, 0.0, start + 2 * minute)
        see(0.0, 300.0, start + minute)

        assertEquals("north", direction(start + 2 * minute))
        assertEquals(start + 2 * minute, tracker.motion(ID)?.positionChangedAtMs)
    }

    @Test
    fun alternatingBetweenTwoSourcesIsNotMovement() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        see(100.0, 0.0, start + minute)
        see(0.0, 0.0, start + 2 * minute)
        assertNull(direction(start + 2 * minute))
        assertNull(tracker.motion(ID)?.positionChangedAtMs)

        see(100.0, 0.0, start + 3 * minute)
        assertNull(direction(start + 3 * minute))
    }

    @Test
    fun turningIsFollowed() {
        startWithoutPosition()
        see(0.0, 0.0, start)
        see(100.0, 0.0, start + minute)
        see(100.0, 100.0, start + 2 * minute)
        assertEquals("east", direction(start + 2 * minute))
    }

    @Test
    fun rapidSmallUpdatesStillAddUp() {
        startWithoutPosition()
        // Walking pace, one update every five seconds, with only fair accuracy.
        var now = start
        for (i in 0..60) {
            now = start + i * 5_000L
            see(i * 7.0, 0.0, now, accuracy = 30.0)
        }
        assertEquals("north", direction(now))
    }

    @Test
    fun memoryIsBounded() {
        for (i in 0..MovementTracker.MAX_INCIDENTS) see(0.0, 0.0, start, id = "incident-$i")
        assertNull(tracker.motion("incident-0"))
        assertNotNull(tracker.motion("incident-${MovementTracker.MAX_INCIDENTS}"))

        tracker.retainOnly(setOf("incident-5"))
        assertNotNull(tracker.motion("incident-5"))
        assertNull(tracker.motion("incident-6"))
    }

    private companion object {
        const val ID = "incident"
        const val METERS_PER_DEGREE = 111_195.0
    }
}
