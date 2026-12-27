package com.travelingsalesman.agap.core.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshTimeSlotTest {
    private fun at(minute: Long) = minute * 60_000L

    @Test
    fun `newer slot wins across the counter wrap`() {
        assertTrue(MeshTimeSlot.isNewer(1003, than = 1000))
        assertFalse(MeshTimeSlot.isNewer(1000, than = 1000))
        assertTrue(MeshTimeSlot.isNewer(2, than = 65_530))
        assertFalse(MeshTimeSlot.isNewer(65_530, than = 2))
    }

    @Test
    fun `expiry tolerates a sender clock slightly ahead but not far ahead`() {
        val now = at(65_536L * 3 + 100)
        assertFalse(MeshTimeSlot.isExpired(100, 120, now))
        assertFalse(MeshTimeSlot.isExpired(115, 120, now))
        assertTrue(MeshTimeSlot.isExpired(116, 120, now))
        assertFalse(MeshTimeSlot.isExpired(65_516, 120, now)) // 120 minutes old, before the wrap
        assertTrue(MeshTimeSlot.isExpired(65_515, 120, now))
    }

    @Test
    fun `creation time is restored from the slot and never lies in the future`() {
        val now = at(65_536L * 3 + 5) + 12_345
        assertEquals(at(65_536L * 3 + 2), MeshTimeSlot.createdAtMs(2, now))
        assertEquals(at(65_536L * 3 - 6), MeshTimeSlot.createdAtMs(65_530, now))
        assertEquals(at(65_536L * 3 + 5), MeshTimeSlot.createdAtMs(9, now))
    }
}
