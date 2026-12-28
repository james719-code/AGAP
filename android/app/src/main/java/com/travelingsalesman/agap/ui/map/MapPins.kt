package com.travelingsalesman.agap.ui.map

import androidx.compose.ui.graphics.Color
import com.travelingsalesman.agap.ui.screens.admin.LIVE_MAP_CLOSED_STATUSES
import com.travelingsalesman.agap.ui.theme.EmergencyType
import com.travelingsalesman.agap.ui.theme.RedPrimary

/** Colors of the map's pins. The legend takes them from here too, so the two always match. */
internal object MapPins {
    const val UNIT_LETTER = "R"
    const val PHONE_LETTERS = "ME"

    val chosenPlace = RedPrimary
    val thisPhone = Color(0xFF2DBE7F)
    val closedIncident = Color(0xFF2DBE7F)

    fun incident(type: String, status: String): Color =
        if (status.uppercase() in LIVE_MAP_CLOSED_STATUSES) closedIncident else EmergencyType.fromCode(type).color

    fun incidentLetter(type: String): String = EmergencyType.fromCode(type).label.take(1)

    fun unit(status: String): Color = when (status.uppercase()) {
        "DISPATCHED", "EN_ROUTE" -> Color(0xFFF0A132)
        "ON_SCENE" -> Color(0xFF2DBE7F)
        "OFFLINE" -> Color(0xFF697079)
        else -> Color(0xFF20A7C8)
    }

    val legend: List<MapLegendEntry> =
        EmergencyType.entries.map { MapLegendEntry(incidentLetter(it.name), it.color, it.label) } + listOf(
            MapLegendEntry("", closedIncident, "Closed incident"),
            MapLegendEntry(UNIT_LETTER, unit("IDLE"), "Idle unit"),
            MapLegendEntry(UNIT_LETTER, unit("DISPATCHED"), "Dispatched unit"),
            MapLegendEntry(UNIT_LETTER, unit("ON_SCENE"), "Unit on scene"),
            MapLegendEntry(UNIT_LETTER, unit("OFFLINE"), "Offline unit"),
            MapLegendEntry(PHONE_LETTERS, thisPhone, "This phone")
        )
}

internal data class MapLegendEntry(val letters: String, val color: Color, val label: String)
