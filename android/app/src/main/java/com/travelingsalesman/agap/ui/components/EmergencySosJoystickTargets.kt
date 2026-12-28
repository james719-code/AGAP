package com.travelingsalesman.agap.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.travelingsalesman.agap.ui.theme.*

@Composable
internal fun JoystickHeader(isLoading: Boolean, isPreview: Boolean = false, compact: Boolean = false) {
    val accent = if (isPreview) AgapStatus.info else AgapStatus.action
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
        // The big SOS button says the same, but nothing else says that this is only practice.
        if (!compact || isPreview) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)) {
                Box(Modifier.size(8.dp).background(accent, AgapShape.circle))
                Text(
                    if (isPreview) "Practice mode" else "Emergency SOS",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
            }
        }
        Text(when {
            isLoading -> "Sending your alert…"
            isPreview -> "Try the SOS controls"
            else -> "Need help now?"
        }, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() })
        Text(if (isPreview) "Drag SOS toward a type to practice. No emergency alert will be sent."
            else "Drag the red button toward the help you need, then release.",
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun PremiumEmergencyTarget(
    option: EmergencyTypeOption, isCandidate: Boolean, isSelected: Boolean,
    enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    showLabel: Boolean = true, labelAlignment: Alignment = Alignment.TopCenter
) {
    val active = isSelected || isCandidate
    DialTarget(
        icon = option.icon, label = option.label, description = option.displayName,
        accent = option.iconTintColor(), active = active, enabled = enabled, onClick = onClick,
        modifier = modifier.semantics { selected = active }, showLabel = showLabel, labelAlignment = labelAlignment
    )
}

/** The place on the dial that opens the list of all types. It is not a type, so it can never be sent. */
@Composable
internal fun MoreTypesTarget(
    isCandidate: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    showLabel: Boolean = true, labelAlignment: Alignment = Alignment.TopCenter
) = DialTarget(
    icon = Icons.Outlined.MoreHoriz, label = MORE_LABEL, description = "More emergency types",
    accent = GrayMore, active = isCandidate, enabled = enabled, onClick = onClick,
    modifier = modifier, showLabel = showLabel, labelAlignment = labelAlignment
)

@Composable
private fun DialTarget(
    icon: ImageVector, label: String, description: String, accent: Color, active: Boolean,
    enabled: Boolean, onClick: () -> Unit, modifier: Modifier, showLabel: Boolean, labelAlignment: Alignment
) {
    val foreground = MaterialTheme.colorScheme.onSurface
    Column(modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs, Alignment.CenterVertically)) {
        Surface(shape = AgapShape.circle,
            color = if (active) accent else MaterialTheme.colorScheme.surface,
            contentColor = if (active) contentColorForAccent(accent) else accent,
            shadowElevation = if (active) 6.dp else 1.dp,
            border = if (active) null else BorderStroke(1.5.dp, accent.copy(alpha = 0.45f))) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = description,
                    tint = if (active) contentColorForAccent(accent) else accent, modifier = Modifier.size(AgapSpacing.xxl))
            }
        }
        if (showLabel) {
            // An administrator can choose a long name. It may be larger than the tap area, which keeps its size.
            Text(label, color = foreground, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.wrapContentSize(labelAlignment, unbounded = true).widthIn(max = 96.dp))
        }
    }
}

/** A wrapping equivalent for labels that no longer fit around the fixed-size dial at large text sizes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LargeTextSosLabels(
    options: List<EmergencyTypeOption>, selectedCode: String, enabled: Boolean,
    modifier: Modifier = Modifier, onMore: (() -> Unit)? = null, onSelected: (String) -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
    ) {
        options.forEach { option ->
            val active = option.code.equals(selectedCode, ignoreCase = true)
            TypeLabel(option.icon, option.label, active, MaterialTheme.colorScheme.onSurface,
                Modifier.selectable(active, enabled, Role.RadioButton) { onSelected(option.code) })
        }
        if (onMore != null) {
            TypeLabel(Icons.Outlined.MoreHoriz, MORE_LABEL, active = false, MaterialTheme.colorScheme.onSurface,
                Modifier.clickable(enabled, role = Role.Button, onClick = onMore))
        }
    }
}

/** An icon beside a whole name, however long that is. */
@Composable
internal fun TypeLabel(icon: ImageVector, label: String, active: Boolean, iconTint: Color, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.heightIn(min = 48.dp).then(modifier),
        shape = AgapShape.md,
        color = if (active) colors.primaryContainer else colors.surface,
        border = BorderStroke(1.dp, if (active) colors.primary else colors.outline)
    ) {
        Row(Modifier.padding(AgapSpacing.sm), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(AgapSpacing.xxl))
            // The weight keeps room for the check mark beside a long name.
            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onSurface,
                modifier = Modifier.weight(1f, fill = false))
            if (active) Icon(Icons.Outlined.CheckCircle, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(AgapSpacing.xl))
        }
    }
}

@Composable
internal fun DragInstruction(
    candidate: EmergencyTypeOption?, isArmed: Boolean, accent: Color, modifier: Modifier = Modifier,
    isPreview: Boolean = false, isOnMore: Boolean = false
) {
    Surface(modifier, shape = AgapShape.md,
        color = if (isArmed) accent else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (isArmed) contentColorForAccent(accent) else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, if (isArmed) accent else MaterialTheme.colorScheme.outlineVariant)) {
        Text(when {
            isOnMore -> if (isArmed) "Release to see all types" else "Keep dragging to see all types"
            isPreview && isArmed -> "Release to sign in • no alert is sent"
            isArmed && candidate != null -> "Release to send ${candidate.displayName} SOS"
            candidate != null -> "Keep dragging to confirm"
            else -> "Move toward an emergency type"
        }, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.sm))
    }
}

@Composable
internal fun JoystickSafetyFooter(isLoading: Boolean, isPreview: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = AgapSpacing.sm, vertical = AgapSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm, Alignment.CenterHorizontally)) {
        Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(when {
            isLoading -> "Sending your alert. Wait for a delivery update."
            isPreview -> "Preview only. Sign in to send an alert."
            else -> "After you release, you have 5 seconds to cancel."
        },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false))
    }
}

private const val MORE_LABEL = "More"
