package com.travelingsalesman.agap.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every type that is switched on must be on the SOS dial or in the list behind More. */
class SosDialTest {
    private val standard = listOf("MEDICAL", "FIRE", "ACCIDENT", "DISASTER", "CRIME")

    @Test
    fun upToSixTypesAllHaveAPlaceAndThereIsNoMore() {
        for (added in 0..1) {
            val dial = SosDial(types(added))
            assertEquals(standard + addedCodes(added), dial.types.codes())
            assertFalse(dial.hasMore)
            assertEquals(5 + added, dial.targetCount)
            repeat(10) { assertFalse(dial.isMore(it)) }
        }
    }

    @Test
    fun withMoreThanSixTypesTheSixthPlaceIsMore() {
        for (added in listOf(2, 3, 8, 15)) {
            val dial = SosDial(types(added))
            assertEquals("The standard types keep their places", standard, dial.types.codes())
            assertEquals("Never more than six places", 6, dial.targetCount)
            assertEquals(listOf(5), (-1..20).filter(dial::isMore))
            assertNull(dial.picked)
        }
    }

    @Test
    fun theListBehindMoreHasEveryTypeOnceWithTheMissingOnesFirst() {
        for (added in listOf(2, 3, 8, 15)) {
            assertEquals(addedCodes(added) + standard, SosDial(types(added)).listed.codes())
            assertEquals(standard + addedCodes(added), SosDial(types(added)).ordered.codes())
        }
    }

    @Test
    fun everyTypeCanTakeAPlaceAndMovesNoOther() {
        for (added in listOf(2, 3, 8, 15)) {
            types(added).forEach { type ->
                val dial = SosDial(types(added), pickedCode = type.code.lowercase())
                assertTrue("${type.code} of ${5 + added} types", type in dial.types)
                assertEquals(standard, dial.types.codes().take(5))
                assertEquals(6, dial.targetCount)
            }
        }
    }

    @Test
    fun aPickedTypeTakesThePlaceOfMore() {
        val dial = SosDial(types(3), pickedCode = "ADDED_B")
        assertEquals("ADDED_B", dial.picked?.code)
        assertEquals("ADDED_B", dial.types[5].code)
        assertFalse(dial.hasMore)
        assertFalse(dial.isMore(5))
    }

    @Test
    fun moreComesBackWhenThePickedTypeIsRemovedOrHasItsOwnPlace() {
        for (code in listOf("REMOVED", "FIRE")) {
            val dial = SosDial(types(3), pickedCode = code)
            assertNull(dial.picked)
            assertTrue(dial.isMore(5))
        }
        // Six types are left, so all of them have a place again.
        assertFalse(SosDial(types(1), pickedCode = "ADDED_B").hasMore)
    }

    @Test
    fun addedTypesFillThePlacesOfStandardOnesThatAreSwitchedOff() {
        val dial = SosDial(types(6).filter { it.code !in listOf("FIRE", "CRIME") })
        assertEquals(listOf("MEDICAL", "ACCIDENT", "DISASTER", "ADDED_A", "ADDED_B"), dial.types.codes())
        assertTrue(dial.isMore(5))
        assertEquals(listOf("ADDED_C", "ADDED_D", "ADDED_E", "ADDED_F"), dial.listed.codes().take(4))
    }

    @Test
    fun withoutTypesTheStandardOnesAreOffered() {
        assertEquals(standard, SosDial(emptyList()).types.codes())
    }

    /** The five standard types and this many added ones, in no useful order. */
    private fun types(added: Int) =
        (defaultEmergencyTypeOptions() + addedCodes(added).map { EmergencyTypeOption(it, "Type ${it.last()}") }).reversed()

    private fun addedCodes(count: Int) = List(count) { "ADDED_${'A' + it}" }

    private fun List<EmergencyTypeOption>.codes() = map { it.code }
}
