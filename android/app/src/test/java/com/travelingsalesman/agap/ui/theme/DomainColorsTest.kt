package com.travelingsalesman.agap.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainColorsTest {

    @Test
    fun emergencyTypeNormalizesCatalogAndLegacyCodes() {
        assertEquals(EmergencyType.MEDICAL, EmergencyType.fromCode("medical"))
        assertEquals(EmergencyType.FIRE, EmergencyType.fromCode("Fire incident"))
        assertEquals(EmergencyType.ACCIDENT, EmergencyType.fromCode("vehicular traffic accident"))
        assertEquals(EmergencyType.CRIME, EmergencyType.fromCode("POLICE"))
        assertEquals(EmergencyType.CRIME, EmergencyType.fromCode("security concern"))
        assertEquals(EmergencyType.DISASTER, EmergencyType.fromCode("Natural calamity"))
    }

    @Test
    fun unknownEmergencyTypeIsAnAccidentAsInTheHostedApi() {
        // Bluetooth packets carry an added type as UNKNOWN.
        listOf("UNKNOWN", "FLOOD", "", null).forEach { code ->
            assertEquals("Code $code", EmergencyType.ACCIDENT, EmergencyType.fromCode(code))
        }
    }

    @Test
    fun disasterPresentationIsDistinctFromCrime() {
        assertEquals("Disaster", EmergencyType.DISASTER.label)
        assertEquals(PurpleDisaster, EmergencyType.DISASTER.color)
        assertNotEquals(EmergencyType.CRIME.color, EmergencyType.DISASTER.color)
    }

    @Test
    fun agencyPresentationIsKeptInItsOwnTaxonomy() {
        assertEquals(AgencyType.MEDICAL, AgencyType.fromCode("HEALTH"))
        assertEquals(AgencyType.FIRE, AgencyType.fromCode("BFP"))
        assertEquals(AgencyType.POLICE, AgencyType.fromCode("PNP"))
        assertEquals(AgencyType.DRRMO, AgencyType.fromCode("DRRMO"))
        assertNull(AgencyType.fromCode("UNKNOWN"))
    }

    @Test
    fun emergencyAccentContentAndBodyTextMeetNormalTextContrast() {
        EmergencyType.entries.forEach { type ->
            assertTrue("${type.label} content contrast", contrast(type.color, contentColorForAccent(type.color)) >= 4.5f)
        }
        assertTrue("More content contrast", contrast(GrayMore, contentColorForAccent(GrayMore)) >= 4.5f)
        listOf(
            PaletteTextPrimaryLight to PaletteBgLight,
            PaletteTextSecondaryLight to PaletteBgLight,
            PaletteTextPrimaryDark to PaletteSurfaceDark,
            PaletteTextSecondaryDark to PaletteSurfaceDark,
            PaletteRedLight to Color.White,
            PaletteRedDark to contentColorForAccent(PaletteRedDark)
        ).forEach { (foreground, background) ->
            assertTrue("Theme text contrast", contrast(foreground, background) >= 4.5f)
        }
    }

    @Test
    fun statusAndTypeColorsCanBeReadAsSmallTextInBothThemes() {
        listOf(
            Triple(LightStatusColors, PaletteTextPrimaryLight, listOf(PaletteBgLight, PaletteSurfaceLight)),
            Triple(DarkStatusColors, PaletteTextPrimaryDark, listOf(PaletteBgDark, PaletteSurfaceDark))
        ).forEach { (status, onSurface, surfaces) ->
            // A badge puts the text on a tint of the same color. These are the strongest tints in use.
            fun assertReadable(name: String, text: Color, tint: Color) =
                (surfaces + tint.compositeOver(surfaces.last())).forEach { background ->
                    val ratio = contrast(text, background)
                    assertTrue("$name on $background is $ratio:1", ratio >= 4.5f)
                }
            listOf(
                status.action to 0.12f, status.success to 0.25f, status.warning to 0.25f, status.info to 0.25f
            ).forEach { (color, tint) ->
                assertReadable("Status $color", color, color.copy(alpha = tint))
            }
            (EmergencyType.entries.map { it.color } + AgencyType.entries.map { it.color }).forEach { color ->
                assertReadable("Type $color", accentAsText(color, onSurface), color.copy(alpha = 0.35f))
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val aLuminance = a.luminance()
        val bLuminance = b.luminance()
        return (maxOf(aLuminance, bLuminance) + 0.05f) /
            (minOf(aLuminance, bLuminance) + 0.05f)
    }
}
