package com.travelingsalesman.agap.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.text.format.DateFormat
import com.travelingsalesman.agap.core.checkin.CheckInStatus
import com.travelingsalesman.agap.core.checkin.CheckInTimer
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.ui.components.LimitTextSize
import com.travelingsalesman.agap.ui.components.countOf
import com.travelingsalesman.agap.ui.theme.*
import java.util.Date

@Composable
internal fun HomeReadiness(
    isOnline: Boolean,
    hasLocationPermission: Boolean,
    gpsEnabled: Boolean,
    hasLocationFix: Boolean,
    meshPeers: Int
) {
    // One instrument strip: the three things that decide whether an SOS can leave this phone.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AgapShape.lg,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            ReadinessCell(
                icon = if (isOnline) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
                title = "Network",
                value = if (isOnline) "Online" else "Offline",
                accent = if (isOnline) AgapStatus.success else AgapStatus.warning,
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ReadinessCell(
                icon = Icons.Outlined.LocationOn,
                title = "Location",
                value = when {
                    !hasLocationPermission -> "Needed"
                    !gpsEnabled -> "GPS off"
                    hasLocationFix -> "Ready"
                    else -> "Finding…"
                },
                accent = when {
                    !hasLocationPermission || !gpsEnabled -> MaterialTheme.colorScheme.error
                    hasLocationFix -> AgapStatus.success
                    else -> AgapStatus.warning
                },
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ReadinessCell(
                icon = Icons.Outlined.Bluetooth,
                title = "Relay",
                value = if (meshPeers == 0) "None" else countOf(meshPeers, "phone"),
                accent = if (meshPeers > 0) AgapStatus.info else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ReadinessCell(icon: ImageVector, title: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    // Beside the icon there is room for about eight letters at normal text size. With larger text or on
    // a narrow phone that left "Offl…", so there the icon goes above and the words get the whole width.
    val roomBesideIcon = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale >= 350f
    val cell = modifier
        .semantics(mergeDescendants = true) {}
        .padding(horizontal = AgapSpacing.sm, vertical = 10.dp)
    if (roomBesideIcon) {
        Row(cell, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ReadinessIcon(icon, accent)
            ReadinessWords(title, value, Modifier.weight(1f))
        }
    } else {
        Column(cell, verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs)) {
            ReadinessIcon(icon, accent)
            LimitTextSize(1.6f) { ReadinessWords(title, value) }
        }
    }
}

@Composable
private fun ReadinessIcon(icon: ImageVector, accent: Color) {
    Box(Modifier.size(28.dp).background(accent.copy(alpha = 0.14f), AgapShape.circle), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
    }
}

/** Value first (what the person needs), label second; no all-caps. */
@Composable
private fun ReadinessWords(title: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
internal fun DetailedReportAction(
    onClick: () -> Unit,
    isOnline: Boolean,
    transmissionMode: TransmissionMode,
    modifier: Modifier = Modifier,
    isPreview: Boolean = false
) {
    val routeMessage = when {
        isPreview -> "Sign in to send a report"
        com.travelingsalesman.agap.BuildConfig.OFFLINE_TEST -> "Saved locally in test mode"
        isOnline && transmissionMode != TransmissionMode.FORCE_BLE_MESH -> "Share details with responders"
        transmissionMode == TransmissionMode.FORCE_INTERNET -> "Saved until internet is available"
        else -> "Can queue for nearby relay"
    }
    HomeActionCard(Icons.Outlined.EditNote, "Report an incident", routeMessage, onClick, modifier)
}

@Composable
internal fun CheckInAction(timer: CheckInTimer?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    fun clock(timeMs: Long) = DateFormat.getTimeFormat(context).format(Date(timeMs))
    val subtitle = when (timer?.status) {
        null -> "Send an SOS if you do not check in on time"
        CheckInStatus.ARMED -> "Running. Check in by ${clock(timer.dueAtMs)}"
        CheckInStatus.RAISING, CheckInStatus.RAISED -> "You missed your check-in"
        CheckInStatus.CHECKED_IN -> "Checked in. Waiting to tell the server"
    }
    HomeActionCard(Icons.Outlined.Timer, "Check-in timer", subtitle, onClick, modifier)
}

@Composable
private fun HomeActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier
) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = AgapShape.lg,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(horizontal = AgapSpacing.lg, vertical = AgapSpacing.md), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgapSpacing.md)) {
            Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondaryContainer, AgapShape.circle),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(AgapSpacing.xxl))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(AgapSpacing.xl))
        }
    }
}
