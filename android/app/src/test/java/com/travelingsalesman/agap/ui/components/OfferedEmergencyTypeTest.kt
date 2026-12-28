package com.travelingsalesman.agap.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** What an open screen falls back to when an administrator removes the chosen type. */
class OfferedEmergencyTypeTest {
    private val flood = EmergencyTypeOption("FLOOD", "Flood")
    private val chemicalSpill = EmergencyTypeOption("CHEMICAL_SPILL", "Chemical spill")

    @Test
    fun aTypeThatIsStillOfferedStaysChosen() {
        assertEquals(flood, (defaultEmergencyTypeOptions() + flood).offeredOrFirst("flood"))
    }

    @Test
    fun aRemovedTypeFallsBackToTheFirstOnTheDial() {
        val types = listOf(flood) + defaultEmergencyTypeOptions().reversed()

        assertEquals("MEDICAL", types.offeredOrFirst("CHEMICAL_SPILL").code)
        assertEquals("FIRE", types.filter { it.code != "MEDICAL" }.offeredOrFirst("MEDICAL").code)
        assertEquals(chemicalSpill, listOf(flood, chemicalSpill).offeredOrFirst("MEDICAL"))
    }
}
