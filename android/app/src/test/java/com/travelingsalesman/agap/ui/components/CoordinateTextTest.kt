package com.travelingsalesman.agap.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CoordinateTextTest {
    @Test
    fun `missing and zero positions are never shown as coordinates`() {
        assertEquals("Location unavailable", coordinateText(0.0, 0.0))
        assertEquals("Location unavailable", coordinateText(null, null))
        assertEquals("13.1391, 123.7438", coordinateText(13.1391, 123.7438, decimals = 4))
    }
}
