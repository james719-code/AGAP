package com.travelingsalesman.agap.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import com.travelingsalesman.agap.ui.theme.GrayMore
import com.travelingsalesman.agap.ui.theme.RedPrimary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What is on the SOS dial. It stays as it is while [isFrozen], such as during a drag, so that a
 * sync cannot put another type under the finger or drop the SOS.
 */
@Composable
internal fun rememberSosDial(
    emergencyTypes: List<EmergencyTypeOption>,
    isFrozen: Boolean,
    pickedCode: String? = null
): State<SosDial> {
    val offered = remember(emergencyTypes, pickedCode) { SosDial(emergencyTypes, pickedCode) }
    return remember { mutableStateOf(offered) }.apply { if (!isFrozen) value = offered }
}

/**
 * Premium radial SOS selector.
 *
 * Safety model:
 * 1. Tapping a target only previews/selects it.
 * 2. Dragging the center handle chooses a target direction.
 * 3. The target locks after the selection threshold.
 * 4. The alert is armed only after the user crosses the outer dispatch ring.
 * 5. Releasing while armed sends exactly that emergency code.
 * 6. Releasing early or cancelling sends nothing.
 * 7. More never sends. It opens the list of all types, and the type picked there takes its place.
 *
 * [compact] makes the words and the dial smaller for a screen that is too low for both.
 */
@Composable
fun EmergencySosJoystick(
    emergencyTypes: List<EmergencyTypeOption>,
    selectedTypeCode: String,
    onTypeSelected: (String) -> Unit,
    onEmergencyTriggered: (String) -> Unit,
    isLoading: Boolean,
    hapticsEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    isPreview: Boolean = false,
    compact: Boolean = false
) {
    var isDragging by remember { mutableStateOf(false) }
    var pickedCode by rememberSaveable { mutableStateOf<String?>(null) }
    var showAllTypes by rememberSaveable { mutableStateOf(false) }
    val dialState = rememberSosDial(emergencyTypes, isFrozen = isDragging, pickedCode)
    val dial = dialState.value
    // Another finger must not open the list in the middle of a drag.
    val openAllTypes: () -> Unit = { if (!isDragging) showAllTypes = true }

    val haptics = LocalHapticFeedback.current
    fun performAlertHaptic() {
        if (hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    val density = LocalDensity.current
    val largeText = density.fontScale > 1.3f

    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var candidateIndex by remember { mutableIntStateOf(-1) }
    var armedHapticPlayed by remember { mutableStateOf(false) }
    fun resetDrag() {
        isDragging = false
        candidateIndex = -1
        dragOffset = Offset.Zero
        armedHapticPlayed = false
    }

    val selectedIndex = dial.types.indexOfFirst {
        it.code.equals(selectedTypeCode, ignoreCase = true)
    }

    val candidate = dial.types.getOrNull(candidateIndex)
    val isOnMore = dial.isMore(candidateIndex)
    val preview = candidate ?: dial.types.getOrNull(selectedIndex)
    val previewColor = if (isOnMore) GrayMore else preview?.iconTintColor() ?: RedPrimary

    Box(
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = if (compact) Modifier else Modifier.padding(vertical = AgapSpacing.sm)
        ) {
            JoystickHeader(
                isLoading = isLoading,
                isPreview = isPreview,
                compact = compact
            )

            if (!compact) Spacer(modifier = Modifier.height(AgapSpacing.sm))

            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = if (compact) 300.dp else 340.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
            ) {
                val containerPx = constraints.maxWidth.toFloat()
                val targetSize = when {
                    largeText -> 64.dp
                    maxWidth < 280.dp -> 72.dp
                    else -> 80.dp
                }
                val targetWidthPx = with(density) { targetSize.toPx() }
                val marginPx = with(density) { 7.dp.toPx() }
                val preferredRingPx = with(density) { 121.dp.toPx() }
                val minimumRingPx = with(density) { 72.dp.toPx() }

                val ringRadiusPx = minOf(
                    preferredRingPx,
                    (containerPx / 2f) - (targetWidthPx / 2f) - marginPx
                ).coerceAtLeast(minimumRingPx)

                val maxDragRadiusPx = (ringRadiusPx - with(density) { 38.dp.toPx() })
                    .coerceAtLeast(with(density) { 54.dp.toPx() })

                val selectionThresholdPx = maxDragRadiusPx * 0.34f
                val dispatchThresholdPx = maxDragRadiusPx * 0.82f
                val distance = offsetMagnitude(dragOffset)

                val isArmed = isDragging && (candidate != null || isOnMore) && distance >= dispatchThresholdPx

                val animatedX by animateFloatAsState(
                    targetValue = if (isDragging) dragOffset.x else 0f,
                    animationSpec = if (isDragging) snap() else spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "premium_sos_x"
                )

                val animatedY by animateFloatAsState(
                    targetValue = if (isDragging) dragOffset.y else 0f,
                    animationSpec = if (isDragging) snap() else spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "premium_sos_y"
                )

                val handleColor by animateColorAsState(
                    targetValue = when {
                        isOnMore -> GrayMore
                        candidate != null -> candidate.iconTintColor()
                        else -> RedPrimary
                    },
                    label = "premium_sos_color"
                )

                val laneColors = dial.types.map { it.iconTintColor() } + listOfNotNull(GrayMore.takeIf { dial.hasMore })
                val canvasSurfaceVariant = MaterialTheme.colorScheme.surfaceVariant
                val canvasOnSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
                val canvasOutline = MaterialTheme.colorScheme.outline
                val canvasDisc = MaterialTheme.colorScheme.surfaceContainerLow
                val centerX = containerPx / 2f
                val centerY = containerPx / 2f
                val step = (2.0 * PI) / dial.targetCount.coerceAtLeast(1)

                Canvas(
                    modifier = Modifier.matchParentSize()
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)

                    // Instrument face: a soft disc with a hairline bezel, no boxed card.
                    drawCircle(
                        color = canvasDisc,
                        radius = ringRadiusPx + 34.dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = canvasOutline.copy(alpha = 0.18f),
                        radius = ringRadiusPx + 34.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )

                    drawCircle(
                        color = canvasSurfaceVariant.copy(alpha = 0.65f),
                        radius = ringRadiusPx,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )

                    // Fine bearing marks make the dial legible as a navigation instrument.
                    repeat(24) { tick ->
                        val angle = -PI / 2 + tick * PI / 12
                        val unit = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                        val outer = ringRadiusPx - 10.dp.toPx()
                        val inner = outer - if (tick % 6 == 0) 6.dp.toPx() else 3.dp.toPx()
                        drawLine(canvasOutline.copy(alpha = 0.55f), center + unit * inner,
                            center + unit * outer, strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                    }

                    drawCircle(
                        color = if (isArmed) previewColor else canvasOnSurfaceVariant.copy(alpha = 0.60f),
                        radius = dispatchThresholdPx,
                        center = center,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(7.dp.toPx(), 7.dp.toPx())
                            )
                        )
                    )

                    laneColors.forEachIndexed { index, laneColor ->
                        val angle = (-PI / 2.0) + (index * step)
                        val lineEndRadius = ringRadiusPx - 39.dp.toPx()
                        val end = Offset(
                            x = center.x + lineEndRadius * cos(angle).toFloat(),
                            y = center.y + lineEndRadius * sin(angle).toFloat()
                        )

                        val isCandidateLane = index == candidateIndex
                        val isSelectedLane = !isDragging && index == selectedIndex

                        drawLine(
                            color = when {
                                isCandidateLane -> laneColor.copy(alpha = 0.88f)
                                isSelectedLane -> laneColor.copy(alpha = 0.55f)
                                else -> canvasOutline.copy(alpha = 0.12f)
                            },
                            start = center,
                            end = end,
                            strokeWidth = when {
                                isCandidateLane -> 3.dp.toPx()
                                isSelectedLane -> 1.5.dp.toPx()
                                else -> 1.dp.toPx()
                            }
                        )

                        drawCircle(
                            color = laneColor.copy(alpha = if (isCandidateLane) 0.90f else 0f),
                            radius = if (isCandidateLane) 4.dp.toPx() else 2.5.dp.toPx(),
                            center = end
                        )
                    }

                    if (isDragging) {
                        val thumbCenter = Offset(center.x + animatedX, center.y + animatedY)

                        drawLine(
                            color = handleColor.copy(alpha = if (isArmed) 0.92f else 0.58f),
                            start = center,
                            end = thumbCenter,
                            strokeWidth = if (isArmed) 5.dp.toPx() else 3.dp.toPx()
                        )

                        drawCircle(
                            color = handleColor.copy(alpha = if (isArmed) 0.16f else 0.08f),
                            radius = if (isArmed) 68.dp.toPx() else 57.dp.toPx(),
                            center = thumbCenter
                        )
                    }
                }

                repeat(dial.targetCount) { index ->
                    val angle = (-PI / 2.0) + (index * step)
                    val targetCenterX = centerX + ringRadiusPx * cos(angle).toFloat()
                    val targetCenterY = centerY + ringRadiusPx * sin(angle).toFloat()
                    val isCandidate = index == candidateIndex
                    // A long name grows away from the SOS button, which would cover it.
                    val labelAlignment = BiasAlignment(-cos(angle).toFloat(), -1f)
                    val targetModifier = Modifier
                        .offset {
                            IntOffset(
                                x = (targetCenterX - targetWidthPx / 2f).roundToInt(),
                                y = (targetCenterY - targetWidthPx / 2f).roundToInt()
                            )
                        }
                        .size(targetSize)
                        .zIndex(if (isCandidate) 4f else 2f)

                    if (dial.isMore(index)) {
                        MoreTypesTarget(
                            isCandidate = isCandidate,
                            enabled = !isLoading,
                            showLabel = !largeText,
                            labelAlignment = labelAlignment,
                            onClick = openAllTypes,
                            modifier = targetModifier
                        )
                    } else {
                        val option = dial.types[index]
                        PremiumEmergencyTarget(
                            option = option,
                            isCandidate = isCandidate,
                            isSelected = option.code.equals(selectedTypeCode, ignoreCase = true),
                            enabled = !isLoading,
                            showLabel = !largeText,
                            labelAlignment = labelAlignment,
                            onClick = {
                                onTypeSelected(option.code)
                                performAlertHaptic()
                            },
                            modifier = targetModifier
                        )
                    }
                }

                // A change of these keys, such as the picker opening, stops the gesture below without a callback.
                LaunchedEffect(isLoading, maxDragRadiusPx) { resetDrag() }

                PremiumSosHandle(
                    isLoading = isLoading,
                    isDragging = isDragging,
                    isArmed = isArmed,
                    candidate = candidate,
                    handleColor = handleColor,
                    isPreview = isPreview,
                    isOnMore = isOnMore,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .testTag("sos-handle")
                        .semantics {
                            contentDescription = "SOS drag control"
                            stateDescription = when {
                                isLoading -> "Sending"
                                isOnMore -> if (isArmed) "Release to see all types" else "More emergency types, keep dragging"
                                isArmed -> if (isPreview) "Release to sign in" else "Release to send ${candidate?.displayName}"
                                candidate != null -> "${candidate.displayName} selected, keep dragging"
                                else -> "Drag toward an emergency type"
                            }
                        }
                        .offset {
                            IntOffset(
                                x = animatedX.roundToInt(),
                                y = animatedY.roundToInt()
                            )
                        }
                        .zIndex(8f)
                        .pointerInput(isLoading, maxDragRadiusPx) {
                            if (!isLoading) {
                                detectDragGestures(
                                    onDragStart = {
                                        resetDrag()
                                        isDragging = true
                                    },
                                    onDragCancel = { resetDrag() },
                                    onDragEnd = {
                                        val target = dialState.value.types.getOrNull(candidateIndex)
                                        val releasedOnMore = dialState.value.isMore(candidateIndex)
                                        val passedRing = offsetMagnitude(dragOffset) >= dispatchThresholdPx
                                        resetDrag()

                                        if (passedRing && releasedOnMore) {
                                            showAllTypes = true
                                        } else if (passedRing && target != null) {
                                            performAlertHaptic()
                                            onEmergencyTriggered(target.code)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val next = clampOffset(
                                            offset = dragOffset + dragAmount,
                                            maxRadius = maxDragRadiusPx
                                        )
                                        dragOffset = next

                                        val nextCandidate = if (offsetMagnitude(next) >= selectionThresholdPx) {
                                            nearestRadialIndex(next, dialState.value.targetCount)
                                        } else {
                                            -1
                                        }

                                        if (nextCandidate != candidateIndex) {
                                            candidateIndex = nextCandidate
                                            dialState.value.types.getOrNull(nextCandidate)?.let { target ->
                                                onTypeSelected(target.code)
                                            }
                                            if (nextCandidate >= 0) performAlertHaptic()
                                        }

                                        val nowArmed = nextCandidate >= 0 &&
                                            offsetMagnitude(next) >= dispatchThresholdPx

                                        if (nowArmed && !armedHapticPlayed) {
                                            armedHapticPlayed = true
                                            performAlertHaptic()
                                        } else if (!nowArmed) {
                                            armedHapticPlayed = false
                                        }
                                    }
                                )
                            }
                        }
                )

            }
            Spacer(Modifier.height(AgapSpacing.sm))
            if (largeText) {
                LargeTextSosLabels(dial.types, selectedTypeCode, !isLoading, onMore = openAllTypes.takeIf { dial.hasMore }) {
                    onTypeSelected(it)
                    performAlertHaptic()
                }
                Spacer(Modifier.height(AgapSpacing.sm))
            }
            // Stays during a drag, because a change of height here could move the dial.
            dial.picked?.takeUnless { isLoading }?.let { PickedTypeHint(it, onShowAll = openAllTypes) }
            if (isDragging) {
                DragInstruction(candidate, armedHapticPlayed, previewColor, Modifier.fillMaxWidth(), isPreview, isOnMore)
            } else {
                JoystickSafetyFooter(isLoading = isLoading, isPreview = isPreview)
            }
        }
    }

    if (showAllTypes) {
        AllEmergencyTypesSheet(
            types = dial.listed,
            selectedCode = selectedTypeCode,
            onPicked = {
                pickedCode = it
                showAllTypes = false
                onTypeSelected(it)
                performAlertHaptic()
            },
            onDismiss = { showAllTypes = false }
        )
    }
}
