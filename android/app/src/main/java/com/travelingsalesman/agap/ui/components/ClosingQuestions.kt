package com.travelingsalesman.agap.ui.components

/** What the button for the next step of a responder's task says. */
internal fun taskStepLabel(step: String): String = when (step) {
    "ACCEPTED" -> "Accept task"
    "EN_ROUTE" -> "Mark en route"
    "ON_SCENE" -> "Mark on scene"
    "COMPLETED" -> "Complete task"
    "CANCELLED" -> "Cancel task"
    else -> readableCode(step)
}

/**
 * The question before [step] closes an incident for good, or null for a step that others can follow.
 * One wrong tap must never end an SOS.
 */
internal fun incidentClosingQuestion(step: String, incident: String, onConfirm: () -> Unit): ConfirmationRequest? {
    val nobodyComes = "$incident will be closed for everyone, and nobody will respond to it. You can't open it again."
    return when (step) {
        "RESOLVED" -> ConfirmationRequest(
            title = "Close as resolved?",
            message = "$incident will be closed for everyone. You can't open it again.",
            confirmLabel = "Close incident",
            destructive = false,
            dismissLabel = "Keep it open",
            onConfirm = onConfirm
        )
        "CANCELLED" -> ConfirmationRequest(
            title = "Cancel this incident?",
            message = nobodyComes,
            confirmLabel = "Cancel incident",
            dismissLabel = "Keep it open",
            onConfirm = onConfirm
        )
        "FALSE_ALARM" -> ConfirmationRequest(
            title = "Mark as a false alarm?",
            message = nobodyComes,
            confirmLabel = "False alarm",
            dismissLabel = "Keep it open",
            onConfirm = onConfirm
        )
        else -> null
    }
}

/** The same for one unit's task. The server closes the whole incident when the first unit completes its task. */
internal fun taskClosingQuestion(step: String, unit: String, incidentId: Long, onConfirm: () -> Unit): ConfirmationRequest? =
    when (step) {
        "COMPLETED" -> ConfirmationRequest(
            title = "Complete this task?",
            message = "Incident #$incidentId will be closed as resolved, also for every other unit. You can't open it again.",
            confirmLabel = "Complete task",
            destructive = false,
            dismissLabel = "Not yet",
            onConfirm = onConfirm
        )
        "CANCELLED" -> ConfirmationRequest(
            title = "Cancel this task?",
            message = "$unit will no longer go to incident #$incidentId. If no other unit is on it, command must assign one again.",
            confirmLabel = "Cancel task",
            dismissLabel = "Keep the task",
            onConfirm = onConfirm
        )
        else -> null
    }

/** Before this phone forgets an SOS from another phone that it still has to upload. */
internal fun deleteWaitingSosQuestion(onConfirm: () -> Unit) = ConfirmationRequest(
    title = "Delete this SOS?",
    message = "It came from another phone, and command may not have it yet. This phone will no longer send it to command.",
    confirmLabel = "Delete SOS",
    dismissLabel = "Keep it",
    onConfirm = onConfirm
)

/** Before an alert leaves the Bluetooth queue. [isOwn]: it was sent from this phone. */
internal fun deleteQueuedAlertQuestion(isOwn: Boolean, onConfirm: () -> Unit) = ConfirmationRequest(
    title = "Delete this waiting alert?",
    message = if (isOwn) "This phone will stop sending it to phones nearby."
        else "It came from another phone. This phone will stop passing it on to phones nearby.",
    confirmLabel = "Delete alert",
    dismissLabel = "Keep it",
    onConfirm = onConfirm
)

internal fun deleteAllWaitingQuestion(onConfirm: () -> Unit) = ConfirmationRequest(
    title = "Delete all waiting alerts?",
    message = "This phone will no longer pass them on. An SOS from someone nearby may then never reach command.",
    confirmLabel = "Delete all",
    dismissLabel = "Keep them",
    onConfirm = onConfirm
)
