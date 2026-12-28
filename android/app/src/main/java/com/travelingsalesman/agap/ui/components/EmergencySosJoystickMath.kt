package com.travelingsalesman.agap.ui.components

import androidx.compose.ui.geometry.Offset
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal fun orderEmergencyTypes(
    source: List<EmergencyTypeOption>
): List<EmergencyTypeOption> {
    val order = listOf(
        "MEDICAL",
        "FIRE",
        "ACCIDENT",
        "DISASTER",
        "CRIME",
        "POLICE"
    )

    return source.sortedWith(
        compareBy<EmergencyTypeOption> {
            val index = order.indexOf(it.code.uppercase(Locale.ROOT))
            if (index == -1) {
                Int.MAX_VALUE
            } else {
                index
            }
        }.thenBy {
            it.displayName
        }
    )
}

/**
 * What the six places on the SOS dial hold. With more than six types, the first five keep their
 * places. The sixth is More, which opens a list of all types, or the type that was picked there.
 */
internal class SosDial(emergencyTypes: List<EmergencyTypeOption>, pickedCode: String? = null) {
    /** All types in their usual order. */
    val ordered: List<EmergencyTypeOption> =
        orderEmergencyTypes(emergencyTypes.ifEmpty { defaultEmergencyTypeOptions() })

    private val fixed = if (ordered.size <= PLACES) ordered else ordered.take(PLACES - 1)
    private val others = ordered.drop(fixed.size)

    val picked: EmergencyTypeOption? = others.firstOrNull { it.code.equals(pickedCode, ignoreCase = true) }

    /** The types that a drag can send. More comes after them and is not a type. */
    val types: List<EmergencyTypeOption> = fixed + listOfNotNull(picked)
    val hasMore: Boolean = others.isNotEmpty() && picked == null
    val targetCount: Int = if (hasMore) types.size + 1 else types.size

    /** All types for the list behind More. Those without a place of their own come first. */
    val listed: List<EmergencyTypeOption> = others + fixed

    fun isMore(index: Int): Boolean = hasMore && index == types.size

    private companion object {
        const val PLACES = 6
    }
}

internal fun clampOffset(
    offset: Offset,
    maxRadius: Float
): Offset {
    val magnitude = offsetMagnitude(offset)

    if (magnitude <= maxRadius || magnitude == 0f) {
        return offset
    }

    val scale = maxRadius / magnitude

    return Offset(
        x = offset.x * scale,
        y = offset.y * scale
    )
}

internal fun offsetMagnitude(
    offset: Offset
): Float {
    return sqrt(
        (offset.x * offset.x) + (offset.y * offset.y)
    )
}

internal fun nearestRadialIndex(
    offset: Offset,
    count: Int
): Int {
    if (count <= 1) {
        return 0
    }

    var bestIndex = 0
    var bestDot = Float.NEGATIVE_INFINITY

    val magnitude = offsetMagnitude(offset).coerceAtLeast(0.0001f)

    val nx = offset.x / magnitude
    val ny = offset.y / magnitude

    val step = (2.0 * PI) / count

    repeat(count) { index ->
        val angle = (-PI / 2.0) + (index * step)

        val tx = cos(angle).toFloat()
        val ty = sin(angle).toFloat()

        val dot = (nx * tx) + (ny * ty)

        if (dot > bestDot) {
            bestDot = dot
            bestIndex = index
        }
    }

    return bestIndex
}
