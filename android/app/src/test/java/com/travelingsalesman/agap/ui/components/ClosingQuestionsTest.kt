package com.travelingsalesman.agap.ui.components

import com.travelingsalesman.agap.domain.model.ResponseSteps
import org.junit.Assert.assertEquals
import org.junit.Test

class ClosingQuestionsTest {
    @Test
    fun everyStepThatClosesAnIncidentAsksFirst() {
        for (step in ResponseSteps.incident.keys) {
            val asks = incidentClosingQuestion(step, "Fire #1") {} != null
            assertEquals(step, ResponseSteps.isIncidentClosed(step), asks)
        }
    }

    @Test
    fun everyStepThatEndsATaskAsksFirst() {
        for ((step, next) in ResponseSteps.dispatch) {
            assertEquals(step, next.isEmpty(), taskClosingQuestion(step, "Rescue 1", 1L) {} != null)
        }
    }

    @Test
    fun theAnswerRunsTheStep() {
        var sent = 0
        taskClosingQuestion("COMPLETED", "Rescue 1", 1L) { sent++ }!!.onConfirm()
        incidentClosingQuestion("CANCELLED", "Fire #1") { sent++ }!!.onConfirm()
        assertEquals(2, sent)
    }
}
