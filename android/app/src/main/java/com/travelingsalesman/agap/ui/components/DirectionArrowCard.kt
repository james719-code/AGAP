package com.travelingsalesman.agap.ui.components

import android.location.Location
import android.os.SystemClock
import android.view.Surface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExploreOff
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.core.routing.haversineMeters
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.location.ArrowBlock
import com.travelingsalesman.agap.location.BearingMath
import com.travelingsalesman.agap.location.HeadingReading
import com.travelingsalesman.agap.location.HeadingStatus
import com.travelingsalesman.agap.location.IncidentMotion
import com.travelingsalesman.agap.ui.screens.report.hasValidIncidentCoordinates
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import com.travelingsalesman.agap.ui.theme.AgapStatus
import com.travelingsalesman.agap.ui.theme.glassCard
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Points from the responder to an incident as the phone turns.
 *
 * Headings arrive many times a second. They are collected here and read only while drawing
 * the arrow, so the map and the rest of the screen do not recompose with them.
 */
@Composable
internal fun DirectionArrowCard(
    incident: IncidentEntity,
    userLocation: Location?,
    motion: IncidentMotion?,
    headings: (displayRotation: () -> Int) -> Flow<HeadingReading>,
    modifier: Modifier = Modifier
) {
    val clock = remember {
        flow {
            while (true) {
                emit(SystemClock.elapsedRealtime())
                delay(CLOCK_INTERVAL_MS)
            }
        }
    }
    val nowMs by clock.collectAsStateWithLifecycle(initialValue = SystemClock.elapsedRealtime())

    val hasIncidentPosition = hasValidIncidentCoordinates(incident.latitude, incident.longitude)
    val responder = userLocation?.takeIf {
        hasValidIncidentCoordinates(it.latitude, it.longitude) &&
            nowMs - it.elapsedRealtimeNanos / 1_000_000L <= RESPONDER_POSITION_STALE_AFTER_MS
    }
    val distanceMeters = responder?.takeIf { hasIncidentPosition }?.let {
        haversineMeters(it.latitude, it.longitude, incident.latitude, incident.longitude)
    }
    val bearing = responder?.takeIf { hasIncidentPosition }?.let {
        BearingMath.bearingDegrees(it.latitude, it.longitude, incident.latitude, incident.longitude)
    }
    val errorMeters = BearingMath.combinedErrorMeters(
        responderAccuracy = responder?.takeIf { it.hasAccuracy() }?.accuracy?.toDouble(),
        incidentAccuracy = incident.gpsAccuracy
    )
    val positionBlock = BearingMath.positionBlock(
        hasIncidentPosition = hasIncidentPosition,
        hasResponderPosition = responder != null,
        distanceMeters = distanceMeters,
        errorMeters = errorMeters
    )

    // The compass stays off when the arrow could not be shown anyway.
    val heading = if (positionBlock == null) rememberHeading(headings) else null
    val compassBlock by remember(heading) {
        derivedStateOf { heading?.value?.let { BearingMath.compassBlock(it.status) } }
    }
    val block = positionBlock ?: compassBlock

    Row(
        modifier = modifier
            .fillMaxWidth()
            .glassCard()
            .padding(AgapSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(ARROW_SIZE), contentAlignment = Alignment.Center) {
            if (block == null && heading != null && bearing != null) {
                Icon(
                    imageVector = Icons.Outlined.Navigation,
                    // Names the compass direction, which stays the same as the phone turns.
                    contentDescription = "Arrow to the incident, " +
                        "${BearingMath.compassName(bearing)} of you",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(ARROW_SIZE)
                        .graphicsLayer {
                            rotationZ = (bearing - (heading.value.degrees ?: 0.0)).toFloat()
                        }
                )
            } else {
                Icon(
                    imageVector = when (block) {
                        ArrowBlock.INCIDENT_POSITION_MISSING,
                        ArrowBlock.RESPONDER_POSITION_MISSING -> Icons.Outlined.LocationOff
                        ArrowBlock.WITHIN_GPS_ERROR -> Icons.Outlined.NearMe
                        else -> Icons.Outlined.ExploreOff
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs)
        ) {
            Text(
                text = when {
                    !hasIncidentPosition -> "Location unavailable"
                    distanceMeters == null || bearing == null -> "Direction to incident"
                    block == ArrowBlock.WITHIN_GPS_ERROR -> "Nearby"
                    else -> "${distanceText(distanceMeters)} ${BearingMath.compassName(bearing)}, straight line"
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            block?.let {
                Text(
                    text = blockText(it, errorMeters),
                    style = MaterialTheme.typography.bodySmall,
                    color = AgapStatus.warning
                )
            }
            if (hasIncidentPosition) {
                val changedAtMs = motion?.positionChangedAtMs
                val travelBearing = motion?.recentBearing(nowMs)
                if (travelBearing != null && changedAtMs != null) {
                    Text(
                        text = "Moving ${BearingMath.compassName(travelBearing)}, " +
                            "seen ${ageText(nowMs - changedAtMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = if (changedAtMs != null) {
                        "Position last changed ${ageText(nowMs - changedAtMs)}"
                    } else {
                        "Age of this position is not known"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun rememberHeading(
    headings: (displayRotation: () -> Int) -> Flow<HeadingReading>
): State<HeadingReading> {
    val view = LocalView.current
    val readings = remember(view, headings) {
        headings { view.display?.rotation ?: Surface.ROTATION_0 }
    }
    return readings.collectAsStateWithLifecycle(
        initialValue = HeadingReading(degrees = null, status = HeadingStatus.STARTING),
        minActiveState = Lifecycle.State.RESUMED
    )
}

private fun blockText(block: ArrowBlock, errorMeters: Double): String = when (block) {
    ArrowBlock.INCIDENT_POSITION_MISSING -> "No position has been received for this incident."
    ArrowBlock.RESPONDER_POSITION_MISSING -> "Waiting for this phone's current GPS position."
    ArrowBlock.WITHIN_GPS_ERROR ->
        "Within the GPS error of about ${distanceText(errorMeters)}, so an arrow could mislead. Look around you."
    ArrowBlock.COMPASS_STARTING -> "Starting the compass…"
    ArrowBlock.COMPASS_UNRELIABLE ->
        "Compass is unreliable. Move the phone in a figure eight, away from metal."
    ArrowBlock.NO_COMPASS -> "This phone has no compass, so the arrow cannot be shown."
}

/** Rounded so the text does not change with every small GPS shift. */
private fun distanceText(meters: Double): String = when {
    meters < 995.0 -> "${(meters / 10.0).roundToInt() * 10} m"
    else -> "%.1f km".format(Locale.US, meters / 1000.0)
}

private fun ageText(ageMs: Long): String {
    val minutes = ageMs / 60_000L
    return when {
        minutes < 1L -> "just now"
        minutes < 60L -> "$minutes min ago"
        else -> "${minutes / 60L} h ago"
    }
}

private val ARROW_SIZE = 56.dp
private const val CLOCK_INTERVAL_MS = 10_000L

/** Fixes normally arrive every few seconds; past this the responder may be somewhere else. */
private const val RESPONDER_POSITION_STALE_AFTER_MS = 3 * 60_000L
