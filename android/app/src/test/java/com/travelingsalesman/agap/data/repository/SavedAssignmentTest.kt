package com.travelingsalesman.agap.data.repository

import com.travelingsalesman.agap.data.remote.dto.DispatchDto
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedAssignmentTest {

    @Test
    fun savedAssignmentReadsBackUnchanged() {
        val dispatch = DispatchDto(
            id = 9L,
            incidentId = 5L,
            unitId = 3L,
            status = "EN_ROUTE",
            dispatchedAt = "2026-12-27T01:00:00Z",
            acceptedAt = "2026-12-27T01:01:00Z",
            departedAt = "2026-12-27T01:02:00Z",
            arrivedAt = "2026-12-27T01:03:00Z",
            completedAt = "2026-12-27T01:04:00Z",
            unitCallsign = "BLE-TEST",
            agencyName = "Agency",
            responderName = "Responder"
        )

        val saved = dispatch.toCached(userId = 42L)

        assertEquals(42L, saved.ownerUserId)
        assertEquals(dispatch, saved.toDto())
    }
}
