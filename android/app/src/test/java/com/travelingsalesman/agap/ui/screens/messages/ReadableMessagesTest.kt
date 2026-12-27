package com.travelingsalesman.agap.ui.screens.messages

import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.IncidentMessageEntity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadableMessagesTest {

    private val incident = IncidentEntity(
        incidentId = "b9249b2a",
        serverIncidentId = 5L,
        targetId = "BLE-TEST",
        emergencyType = "MEDICAL",
        latitude = 13.14,
        longitude = 123.74,
        timestamp = 1L,
        status = "DISPATCHED"
    )

    /** Collects while the state goes through [steps]; returns the incidents that were opened. */
    private fun openedIncidents(vararg steps: OperationalChatUiState): List<String> = runBlocking {
        val opened = mutableListOf<String>()
        val states = MutableStateFlow(OperationalChatUiState())
        val job = launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) {
            readableMessages(states) { key -> opened += key; flowOf(emptyList<IncidentMessageEntity>()) }
                .collect {}
        }
        steps.forEach { states.value = it }
        job.cancel()
        opened
    }

    @Test
    fun opensWhenTheIncidentArrivesAfterTheAssignment() {
        val assigned = OperationalChatUiState(userRole = "RESPONDER", responderIncidentIds = setOf(5L))
        assertEquals(listOf("b9249b2a"), openedIncidents(assigned, assigned.copy(activeIncident = incident)))
    }

    @Test
    fun opensWhenTheAssignmentArrivesAfterTheIncident() {
        val waiting = OperationalChatUiState(userRole = "RESPONDER", activeIncident = incident)
        assertEquals(listOf("b9249b2a"), openedIncidents(waiting, waiting.copy(responderIncidentIds = setOf(5L))))
    }

    @Test
    fun doesNotReopenWhenOnlyOtherFieldsChange() {
        val open = OperationalChatUiState(userRole = "ADMIN", activeIncident = incident)
        assertEquals(listOf("b9249b2a"), openedIncidents(open, open.copy(isSendingMessage = true)))
    }

    @Test
    fun staysClosedWithoutPermission() {
        assertNull(OperationalChatUiState(userRole = "RESPONDER", activeIncident = incident).readableIncidentKey())
        assertNull(OperationalChatUiState(userRole = "CITIZEN", activeIncident = incident).readableIncidentKey())
    }
}
