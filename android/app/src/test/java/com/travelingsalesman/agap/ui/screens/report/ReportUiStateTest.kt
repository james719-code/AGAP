package com.travelingsalesman.agap.ui.screens.report

import com.travelingsalesman.agap.domain.model.LocationSource
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportUiStateTest {

    @Test
    fun automaticLocationFailureDoesNotMakeANewReportDirty() {
        val state = ReportUiState(locationSource = LocationSource.UNKNOWN)

        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun citizenEnteredDetailsAndManualLocationMakeAReportDirty() {
        assertTrue(ReportUiState(description = "Smoke near the bridge").hasUnsavedChanges)
        assertTrue(ReportUiState(selectedType = "FIRE").hasUnsavedChanges)
        assertTrue(ReportUiState(isLocationManuallySelected = true).hasUnsavedChanges)
    }

    @Test
    fun submittedReportDoesNotPromptForDiscard() {
        val state = ReportUiState(
            phase = ReportPhase.SUBMITTED,
            description = "Smoke near the bridge",
            isLocationManuallySelected = true
        )

        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun onlyRealGpsOrMapCoordinatesUnlockSubmission() {
        val gpsFix = ReportUiState(
            locationSource = LocationSource.GPS,
            latitude = 13.1391,
            longitude = 123.7438
        )
        val mapPin = ReportUiState(
            locationSource = LocationSource.MAP_PIN,
            latitude = 13.1402,
            longitude = 123.7423,
            isLocationManuallySelected = true
        )
        val fallbackCoordinates = ReportUiState(
            locationSource = LocationSource.GPS,
            latitude = 0.0,
            longitude = 0.0
        )
        val unknownSource = ReportUiState(
            locationSource = LocationSource.UNKNOWN,
            latitude = 13.1391,
            longitude = 123.7438
        )

        assertTrue(gpsFix.hasConfirmedIncidentLocation)
        assertTrue(gpsFix.canSubmit)
        assertTrue(mapPin.hasConfirmedIncidentLocation)
        assertFalse(fallbackCoordinates.hasConfirmedIncidentLocation)
        assertFalse(fallbackCoordinates.canSubmit)
        assertFalse(unknownSource.hasConfirmedIncidentLocation)
    }

    @Test
    fun locallySavedReportCannotBeSubmittedAgain() {
        val state = ReportUiState(
            locationSource = LocationSource.MAP_PIN,
            latitude = 13.1391,
            longitude = 123.7438,
            isReportSavedLocally = true
        )

        assertFalse(state.canEditDraft)
        assertFalse(state.canSubmit)
        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun aTypeRemovedWhileTheFormIsOpenIsNotReported() {
        val state = ReportUiState(selectedType = "FIRE")
        assertEquals("FIRE", state.reportedType)

        assertEquals("MEDICAL", state.copy(emergencyTypes = offeredWithout("FIRE")).reportedType)
        assertEquals("FIRE", state.copy(emergencyTypes = offeredWithout("CRIME")).reportedType)
    }

    @Test
    fun removingTheDefaultTypeDoesNotMakeANewReportDirty() {
        val state = ReportUiState(emergencyTypes = offeredWithout("MEDICAL"))

        assertEquals("FIRE", state.reportedType)
        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun theFormOffersTheStandardTypesThatWereNotRemoved() {
        val flood = EmergencyTypeOption("FLOOD", "Flood")

        assertEquals(
            listOf("MEDICAL", "FIRE", "ACCIDENT", "DISASTER", "CRIME"),
            ReportUiState().emergencyTypes.map { it.code }
        )
        assertEquals(
            listOf("MEDICAL", "ACCIDENT", "DISASTER", "CRIME"),
            reportTypeOptions(offeredWithout("FIRE") + flood).map { it.code }
        )
        // The form must never be without a choice.
        assertEquals(listOf(flood), reportTypeOptions(listOf(flood)))
    }

    private fun offeredWithout(code: String) = reportTypeOptions(defaultEmergencyTypeOptions().filter { it.code != code })
}
