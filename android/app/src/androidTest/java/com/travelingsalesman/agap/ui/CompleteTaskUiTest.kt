package com.travelingsalesman.agap.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.travelingsalesman.agap.data.remote.dto.DispatchDto
import com.travelingsalesman.agap.ui.screens.responder.DispatchDashboardCard
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Completing a task closes the incident for everyone, so a wrong or double tap must not do it. */
class CompleteTaskUiTest {
    @get:Rule val compose = createComposeRule()

    private var task by mutableStateOf(DispatchDto(id = 1, incidentId = 7, unitId = 3, status = "EN_ROUTE", unitCallsign = "RESCUE 1"))
    private val sent = mutableListOf<String>()

    private fun show() = compose.setContent {
        AGAPTheme(darkTheme = false) {
            DispatchDashboardCard(task, incident = null, isSelected = false, isNew = false, onSelect = {}) { step ->
                sent += step
                task = task.copy(status = step)
            }
        }
    }

    private fun answer(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isDialog())).performClick()

    @Test fun aSecondTapOnTheSamePlaceClosesNothing() {
        show()
        compose.onNodeWithText("Mark on scene").performClick()
        // The button for the next step is now in the same place.
        compose.onNodeWithText("Complete task").performClick()
        assertEquals(listOf("ON_SCENE"), sent)

        answer("Not yet")
        compose.onAllNodesWithText("Complete this task?").assertCountEquals(0)
        assertEquals(listOf("ON_SCENE"), sent)
    }

    @Test fun completingWorksAfterTheQuestion() {
        task = task.copy(status = "ON_SCENE")
        show()
        compose.onNodeWithText("Complete task").performClick()
        answer("Complete task")
        assertEquals(listOf("COMPLETED"), sent)
        compose.onAllNodesWithText("Complete this task?").assertCountEquals(0)
    }
}
