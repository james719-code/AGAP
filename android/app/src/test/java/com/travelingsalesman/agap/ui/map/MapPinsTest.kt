package com.travelingsalesman.agap.ui.map

import androidx.compose.ui.graphics.luminance
import com.travelingsalesman.agap.ui.theme.EmergencyType
import com.travelingsalesman.agap.ui.theme.contentColorForAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapPinsTest {
    @Test
    fun legendShowsEveryPinTheMapCanDraw() {
        val shown = MapPins.legend.map { it.letters to it.color }

        EmergencyType.entries.forEach {
            assertTrue(it.name, (MapPins.incidentLetter(it.name) to MapPins.incident(it.name, "RECEIVED")) in shown)
        }
        listOf("IDLE", "DISPATCHED", "EN_ROUTE", "ON_SCENE", "OFFLINE").forEach {
            assertTrue(it, (MapPins.UNIT_LETTER to MapPins.unit(it)) in shown)
        }
        assertTrue((MapPins.PHONE_LETTERS to MapPins.thisPhone) in shown)
    }

    @Test
    fun everyClosedIncidentLooksClosed() {
        listOf("RESOLVED", "CANCELLED", "FALSE_ALARM", "resolved").forEach {
            assertEquals(it, MapPins.closedIncident, MapPins.incident("FIRE", it))
        }
        assertEquals(EmergencyType.FIRE.color, MapPins.incident("FIRE", "DISPATCHED"))
    }

    @Test
    fun lettersOnPinsCanBeRead() {
        (MapPins.legend.map { it.color } + MapPins.chosenPlace).forEach { fill ->
            val letter = contentColorForAccent(fill)
            val (light, dark) = listOf(fill.luminance(), letter.luminance()).sortedDescending()
            val contrast = (light + 0.05f) / (dark + 0.05f)
            assertTrue("$fill: $contrast", contrast >= 4.5f)
        }
    }
}
