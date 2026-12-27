package com.travelingsalesman.agap.location

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationFixPolicyTest {
    private val now = 10_000_000L

    private fun fix(ageMs: Long, accuracy: Float?, speed: Float? = null) =
        FixQuality(now - ageMs, accuracy, speed)

    @Test
    fun anyFixBeatsNoFix() {
        assertTrue(LocationFixPolicy.shouldReplace(null, fix(0, null)))
    }

    @Test
    fun coarseNetworkFixDoesNotDisplaceRecentGps() {
        assertFalse(LocationFixPolicy.shouldReplace(fix(5_000, 5f), fix(0, 800f)))
    }

    @Test
    fun lateGpsFixReplacesNewerCoarseFix() {
        assertTrue(LocationFixPolicy.shouldReplace(fix(0, 800f), fix(1_000, 5f)))
    }

    @Test
    fun slightlyWorseGpsIsAcceptedWhileMoving() {
        assertTrue(LocationFixPolicy.shouldReplace(fix(5_000, 5f), fix(0, 12f)))
        assertTrue(LocationFixPolicy.shouldReplace(fix(5_000, 5f, speed = 20f), fix(0, 60f)))
    }

    @Test
    fun oldPreciseFixLosesToAnyLiveFix() {
        val hourOld = fix(3_600_000, 4f)
        assertTrue(LocationFixPolicy.shouldReplace(hourOld, fix(0, 2_000f)))
        assertFalse(LocationFixPolicy.shouldReplace(fix(0, 2_000f), hourOld))
    }

    @Test
    fun missingAccuracyIsNeverTreatedAsPerfect() {
        assertFalse(LocationFixPolicy.shouldReplace(fix(0, 20f), fix(0, null)))
        assertFalse(LocationFixPolicy.isImmediatelyUsable(fix(0, null), now))
    }

    @Test
    fun onlyRecentAccurateFixSkipsTheLiveRequest() {
        assertTrue(LocationFixPolicy.isImmediatelyUsable(fix(10_000, 30f), now))
        assertFalse(LocationFixPolicy.isImmediatelyUsable(fix(10_001, 5f), now))
        assertFalse(LocationFixPolicy.isImmediatelyUsable(fix(0, 31f), now))
    }

    @Test
    fun accuracyIsOnlyClaimedForCurrentFixes() {
        assertTrue(LocationFixPolicy.isCurrent(fix(30_000, 5f), now))
        assertFalse(LocationFixPolicy.isCurrent(fix(30_001, 5f), now))
    }
}
