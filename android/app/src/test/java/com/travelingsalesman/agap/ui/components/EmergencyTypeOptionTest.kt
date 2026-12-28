package com.travelingsalesman.agap.ui.components

import com.travelingsalesman.agap.data.local.entity.EmergencyTypeEntity
import com.travelingsalesman.agap.ui.theme.EmergencyType
import org.junit.Assert.assertEquals
import org.junit.Test

class EmergencyTypeOptionTest {

    @Test
    fun addedTypeKeepsItsRealName() {
        assertEquals("Flood Rescue", added("FLOOD", "Flood Rescue", "DRRMO").label)
        // This code contains the name of a standard type, but it is a different type.
        assertEquals("Forest Fire", added("WILDFIRE", "Forest Fire", "DRRMO").label)
    }

    @Test
    fun addedTypeTakesItsIconAndColorFromItsAgency() {
        val expected = mapOf(
            "POLICE" to EmergencyType.CRIME,
            "FIRE" to EmergencyType.FIRE,
            "MEDICAL" to EmergencyType.MEDICAL,
            "DRRMO" to EmergencyType.DISASTER,
            "RESCUE" to EmergencyType.ACCIDENT,
            "VOLUNTEER" to EmergencyType.ACCIDENT,
            null to EmergencyType.ACCIDENT
        )
        expected.forEach { (agency, type) ->
            val option = added("WILDFIRE", "Forest Fire", agency)
            assertEquals("Icon for agency $agency", type.icon, option.icon)
            assertEquals("Color for agency $agency", type.color, option.iconTintColor())
        }
    }

    @Test
    fun standardTypeKeepsItsShortLabelIconAndColor() {
        // An administrator can rename a standard type and choose another agency for it.
        EmergencyType.entries.forEach { type ->
            listOf(type.name, type.name.lowercase()).forEach { code ->
                val option = added(code, "${type.label} Emergency", "VOLUNTEER")
                assertEquals(type.label, option.label)
                assertEquals(type.icon, option.icon)
                assertEquals(type.color, option.iconTintColor())
            }
        }
    }

    @Test
    fun reportShowsTheNameOfItsType() {
        // The SOS button sends codes in capitals.
        val types = defaultEmergencyTypeOptions() + added("flood", "Flood Rescue", "DRRMO")
        assertEquals("Flood Rescue", types.forCode("FLOOD").label)
        assertEquals(EmergencyType.DISASTER.color, types.forCode("FLOOD").iconTintColor())
        assertEquals("Crime", types.forCode("CRIME").label)
    }

    @Test
    fun reportOfATypeThatIsNoLongerOfferedShowsItsCode() {
        val types = listOf(added("FLOOD", "Flood Rescue", "DRRMO"))
        assertEquals("LANDSLIDE", types.forCode("LANDSLIDE").label)
        assertEquals(EmergencyType.ACCIDENT.icon, types.forCode("LANDSLIDE").icon)
        assertEquals("Crime", types.forCode("CRIME").label)
        assertEquals(EmergencyType.CRIME.icon, types.forCode("CRIME").icon)
    }

    private fun added(code: String, name: String, agency: String?): EmergencyTypeOption =
        listOf(EmergencyTypeEntity(id = 6, code = code, name = name, targetAgencyType = agency))
            .toEmergencyTypeOptions()
            .single()
}
