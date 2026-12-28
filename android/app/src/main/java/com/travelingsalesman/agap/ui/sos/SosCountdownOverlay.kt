package com.travelingsalesman.agap.ui.sos

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.travelingsalesman.agap.core.sos.SosCountdownUiState
import com.travelingsalesman.agap.ui.components.LimitTextSize
import com.travelingsalesman.agap.ui.theme.AgapShape
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import com.travelingsalesman.agap.ui.theme.SosOverlayRed

/**
 * Full-screen cancel window shown after the SOS control is released.
 *
 * Design notes (see Android Emergency SOS): a short, clearly counted delay with
 * one obvious escape. Cancel is the largest control; Back also cancels. The
 * screen is modal so the person cannot navigate away while it is counting.
 */
@Composable
fun SosCountdownOverlay(
    state: SosCountdownUiState,
    hapticsEnabled: Boolean,
    onCancel: () -> Unit,
    onSendNow: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.secondsRemaining) {
        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Dialog(
        onDismissRequest = onCancel, // system Back cancels
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = true,
            decorFitsSystemWindows = false
        )
    ) {
        DialogSystemIcons(background = SosOverlayRed)
        SosCountdownContent(state, onCancel, onSendNow)
    }
}

/** A clock and battery that can be read on [background]. A dialog has its own window, so the page's do not apply. */
@Composable
internal fun DialogSystemIcons(background: Color) {
    val view = LocalView.current
    val darkIcons = background.luminance() > 0.5f
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = darkIcons
                isAppearanceLightNavigationBars = darkIcons
            }
        }
    }
}

/**
 * Fits every screen, also a small phone, a phone held sideways, and large text. The buttons get their
 * full size first and the ring takes what is left, because someone has only seconds to find Cancel.
 */
@Composable
internal fun SosCountdownContent(state: SosCountdownUiState, onCancel: () -> Unit, onSendNow: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(SosOverlayRed)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        if (maxWidth > maxHeight) {
            val roomForNote = maxHeight / fontScale >= 280.dp
            Row(
                Modifier
                    .widthIn(max = 760.dp)
                    .heightIn(max = 420.dp)
                    .padding(horizontal = AgapSpacing.xxl, vertical = AgapSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(AgapSpacing.xxl)
            ) {
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CountdownRing(state, Modifier.weight(1f))
                    if (roomForNote) {
                        Spacer(Modifier.size(AgapSpacing.md))
                        LocationNote()
                    }
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CountdownWords(state)
                    }
                    Spacer(Modifier.size(AgapSpacing.sm))
                    CountdownButtons(onCancel, onSendNow)
                }
            }
        } else {
            val roomForNote = maxHeight / fontScale >= 500.dp
            Column(
                Modifier
                    .widthIn(max = 480.dp)
                    .heightIn(max = 700.dp)
                    .padding(AgapSpacing.xxl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    CountdownWords(state)
                    CountdownRing(state, Modifier.weight(1f).padding(vertical = AgapSpacing.lg))
                    if (roomForNote) LocationNote()
                }
                Spacer(Modifier.size(AgapSpacing.xxl))
                CountdownButtons(onCancel, onSendNow)
            }
        }
    }
}

@Composable
private fun CountdownWords(state: SosCountdownUiState) = LimitTextSize(1.3f) {
    Text(
        text = "Sending ${state.emergencyLabel} SOS",
        color = Color.White,
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        textAlign = TextAlign.Center,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semantics { heading() }
    )
    Spacer(Modifier.size(AgapSpacing.sm))
    Text(
        text = "Tap Cancel if this was a mistake.",
        color = Color.White.copy(alpha = 0.85f),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun CountdownRing(state: SosCountdownUiState, modifier: Modifier) {
    val progress by animateFloatAsState(state.progress, animationSpec = tween(120), label = "sos_countdown_progress")
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            Modifier.sizeIn(maxWidth = 220.dp, maxHeight = 220.dp).aspectRatio(1f),
            contentAlignment = Alignment.Center
        ) {
            val numberSize = with(LocalDensity.current) { (maxWidth * 0.44f).toSp() }
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.064f
                val inset = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(
                    color = Color.White.copy(alpha = 0.18f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke)
                )
                drawArc(
                    color = Color.White,
                    startAngle = -90f,
                    sweepAngle = 360f * (1f - progress),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
            Text(
                text = state.secondsRemaining.toString(),
                color = Color.White,
                fontSize = numberSize,
                lineHeight = numberSize,
                fontWeight = FontWeight.Black,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "Sending in ${state.secondsRemaining} seconds"
                }
            )
        }
    }
}

@Composable
private fun LocationNote() {
    Row(
        Modifier
            .background(Color.White.copy(alpha = 0.12f), AgapShape.pill)
            .padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.xs)
    ) {
        Icon(Icons.Outlined.LocationOn, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(
            "Your location will be shared with responders",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun CountdownButtons(onCancel: () -> Unit, onSendNow: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)) {
        // Cancel is the dominant control: biggest, highest contrast, first in focus order.
        Button(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            shape = AgapShape.pill,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SosOverlayRed)
        ) {
            Icon(Icons.Outlined.Close, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.size(AgapSpacing.sm))
            Text("Cancel", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
        OutlinedButton(
            onClick = onSendNow,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = AgapShape.pill,
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Text("Send now", style = MaterialTheme.typography.labelLarge)
        }
    }
}
