package com.travelingsalesman.agap.ui.components

import com.travelingsalesman.agap.ui.screens.report.hasValidIncidentCoordinates
import java.util.Locale

/** 0,0 is how AGAP stores "no location", so it is never shown as a position. */
internal fun coordinateText(latitude: Double?, longitude: Double?, decimals: Int = 5): String =
    if (hasValidIncidentCoordinates(latitude, longitude)) {
        "%.${decimals}f, %.${decimals}f".format(Locale.US, latitude, longitude)
    } else {
        "Location unavailable"
    }
