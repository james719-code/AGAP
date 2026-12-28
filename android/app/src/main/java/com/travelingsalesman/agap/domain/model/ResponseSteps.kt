package com.travelingsalesman.agap.domain.model

import java.util.Locale

/**
 * The next steps the server accepts, copied from `functions/shared/incidents.mjs`. A button for any other
 * step would only bring back an error. `ResponseStepsTest` fails when the two are different.
 */
object ResponseSteps {
    val incident = mapOf(
        "CREATED" to listOf("QUEUED", "RECEIVED", "CANCELLED"),
        "QUEUED" to listOf("RECEIVED", "CANCELLED"),
        "RECEIVED" to listOf("ACKNOWLEDGED", "DISPATCHED", "CANCELLED", "FALSE_ALARM"),
        "ACKNOWLEDGED" to listOf("DISPATCHED", "CANCELLED", "FALSE_ALARM"),
        "DISPATCHED" to listOf("EN_ROUTE", "ON_SCENE", "RESOLVED", "CANCELLED"),
        "EN_ROUTE" to listOf("ON_SCENE", "RESOLVED", "CANCELLED"),
        "ON_SCENE" to listOf("RESOLVED", "FALSE_ALARM"),
        "RESOLVED" to emptyList(),
        "CANCELLED" to emptyList(),
        "FALSE_ALARM" to emptyList()
    )

    /** The steps of one unit's task. */
    val dispatch = mapOf(
        "ASSIGNED" to listOf("ACCEPTED", "CANCELLED"),
        "ACCEPTED" to listOf("EN_ROUTE", "CANCELLED"),
        "EN_ROUTE" to listOf("ON_SCENE", "COMPLETED", "CANCELLED"),
        "ON_SCENE" to listOf("COMPLETED"),
        "COMPLETED" to emptyList(),
        "CANCELLED" to emptyList()
    )

    fun afterIncident(status: String): List<String> = incident[status.asCode()].orEmpty()

    fun afterDispatch(status: String): List<String> = dispatch[status.asCode()].orEmpty()

    fun isIncidentClosed(status: String): Boolean = incident[status.asCode()]?.isEmpty() == true

    /** The status of the incident after one unit's task moved to [task]. The server decides it the same way. */
    fun incidentAfterTask(status: String, task: String, othersActive: Boolean): String {
        val current = status.asCode()
        return when (task.asCode()) {
            "EN_ROUTE" -> if (current == "DISPATCHED") "EN_ROUTE" else status
            "ON_SCENE" -> if (current == "DISPATCHED" || current == "EN_ROUTE") "ON_SCENE" else status
            "COMPLETED" -> if (current in inResponse) "RESOLVED" else status
            "CANCELLED" -> if (current in inResponse && !othersActive) "RECEIVED" else status
            else -> status
        }
    }

    private val inResponse = setOf("DISPATCHED", "EN_ROUTE", "ON_SCENE")

    private fun String.asCode() = trim().uppercase(Locale.ROOT)
}
