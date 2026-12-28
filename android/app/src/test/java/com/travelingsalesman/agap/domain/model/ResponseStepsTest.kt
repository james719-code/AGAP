package com.travelingsalesman.agap.domain.model

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseStepsTest {
    private val server = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "functions/shared/incidents.mjs") }
        .first { it.exists() }
        .readText()

    /** Reads `export const <name> = { STATUS: ['NEXT', ...], ... };` */
    private fun serverSteps(name: String): Map<String, List<String>> {
        val table = server.substringAfter("export const $name = {").substringBefore("};")
        return Regex("""(\w+): \[([^\]]*)]""").findAll(table).associate { match ->
            match.groupValues[1] to Regex("\\w+").findAll(match.groupValues[2]).map { it.value }.toList()
        }
    }

    @Test
    fun theAppOffersExactlyWhatTheServerAccepts() {
        assertEquals(serverSteps("transitions"), ResponseSteps.incident)
        assertEquals(serverSteps("dispatchTransitions"), ResponseSteps.dispatch)
    }

    @Test
    fun aClosedIncidentHasNoNextStep() {
        for (status in listOf("RESOLVED", "CANCELLED", "false_alarm")) {
            assertTrue(status, ResponseSteps.isIncidentClosed(status))
            assertTrue(status, ResponseSteps.afterIncident(status).isEmpty())
        }
        assertFalse(ResponseSteps.isIncidentClosed("RECEIVED"))
        assertFalse("An unknown status is not a closed one", ResponseSteps.isIncidentClosed("SOMETHING_NEW"))
    }

    @Test
    fun aTaskMovesItsIncidentAsOnTheServer() {
        fun after(status: String, task: String, othersActive: Boolean = false) =
            ResponseSteps.incidentAfterTask(status, task, othersActive)

        assertEquals("DISPATCHED", after("DISPATCHED", "ACCEPTED"))
        assertEquals("EN_ROUTE", after("DISPATCHED", "EN_ROUTE"))
        assertEquals("A second unit on its way takes nothing back", "ON_SCENE", after("ON_SCENE", "EN_ROUTE"))
        assertEquals("ON_SCENE", after("EN_ROUTE", "ON_SCENE"))
        assertEquals("The first unit that is done closes it", "RESOLVED", after("ON_SCENE", "COMPLETED", othersActive = true))
        assertEquals("RECEIVED", after("EN_ROUTE", "CANCELLED"))
        assertEquals("EN_ROUTE", after("EN_ROUTE", "CANCELLED", othersActive = true))
        for (task in ResponseSteps.dispatch.keys) assertEquals(task, "FALSE_ALARM", after("FALSE_ALARM", task))
    }
}
