package com.travelingsalesman.agap.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TextHelpersTest {
    @Test
    fun codesReadLikeWords() {
        assertEquals("En route", readableCode("EN_ROUTE"))
        assertEquals("Resolved", readableCode("RESOLVED"))
        assertEquals("", readableCode(""))
    }

    @Test
    fun onlyOneIsSingular() {
        assertEquals("0 units", countOf(0, "unit"))
        assertEquals("1 unit", countOf(1, "unit"))
        assertEquals("2 units", countOf(2, "unit"))
        assertEquals("2 agencies", countOf(2, "agency", "agencies"))
    }
}
