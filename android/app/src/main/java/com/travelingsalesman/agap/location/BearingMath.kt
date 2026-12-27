package com.travelingsalesman.agap.location

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Why the arrow to an incident is hidden. */
internal enum class ArrowBlock {
    INCIDENT_POSITION_MISSING,
    RESPONDER_POSITION_MISSING,
    WITHIN_GPS_ERROR,
    COMPASS_STARTING,
    COMPASS_UNRELIABLE,
    NO_COMPASS
}

/** Angles are degrees clockwise from north. */
internal object BearingMath {
    /** Assumed for a position with no reported accuracy, such as a map pin. */
    const val UNKNOWN_ACCURACY_METERS = 100.0

    private val COMPASS_NAMES = listOf(
        "north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"
    )

    /** Wraps any angle into 0 (inclusive) to 360 (exclusive). */
    fun normalizeDegrees(degrees: Double): Double {
        val wrapped = degrees.mod(360.0)
        // A tiny negative angle can round up to exactly 360.
        return if (wrapped >= 360.0) 0.0 else wrapped
    }

    /** Initial great-circle bearing from the first point to the second. */
    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val lat1Rad = Math.toRadians(lat1)
        val lat2Rad = Math.toRadians(lat2)
        val deltaLon = Math.toRadians(lon2 - lon1)
        val y = sin(deltaLon) * cos(lat2Rad)
        val x = cos(lat1Rad) * sin(lat2Rad) - sin(lat1Rad) * cos(lat2Rad) * cos(deltaLon)
        return normalizeDegrees(Math.toDegrees(atan2(y, x)))
    }

    /** Shortest signed turn between two angles, from -180 to 180. Positive is clockwise. */
    fun angleDifference(from: Double, to: Double): Double {
        val turn = normalizeDegrees(to - from)
        return if (turn > 180.0) turn - 360.0 else turn
    }

    /** Moves [previous] toward [next] by [factor] (0 to 1), taking the short way round. */
    fun smoothDegrees(previous: Double?, next: Double, factor: Double): Double =
        if (previous == null) {
            normalizeDegrees(next)
        } else {
            normalizeDegrees(previous + angleDifference(previous, next) * factor)
        }

    fun compassName(degrees: Double): String =
        COMPASS_NAMES[floor(normalizeDegrees(degrees) / 45.0 + 0.5).toInt() % COMPASS_NAMES.size]

    /** The stored value 0 means the accuracy is unknown, never that it is perfect. */
    fun effectiveAccuracy(accuracyMeters: Double?): Double =
        accuracyMeters?.takeIf { it.isFinite() && it > 0.0 } ?: UNKNOWN_ACCURACY_METERS

    fun combinedErrorMeters(responderAccuracy: Double?, incidentAccuracy: Double?): Double =
        effectiveAccuracy(responderAccuracy) + effectiveAccuracy(incidentAccuracy)

    /** The position half of the arrow rule. A null result means only the compass is left to check. */
    fun positionBlock(
        hasIncidentPosition: Boolean,
        hasResponderPosition: Boolean,
        distanceMeters: Double?,
        errorMeters: Double
    ): ArrowBlock? = when {
        !hasIncidentPosition -> ArrowBlock.INCIDENT_POSITION_MISSING
        !hasResponderPosition || distanceMeters == null -> ArrowBlock.RESPONDER_POSITION_MISSING
        distanceMeters <= errorMeters -> ArrowBlock.WITHIN_GPS_ERROR
        else -> null
    }

    /** The compass half of the arrow rule. */
    fun compassBlock(status: HeadingStatus): ArrowBlock? = when (status) {
        HeadingStatus.STARTING -> ArrowBlock.COMPASS_STARTING
        HeadingStatus.UNRELIABLE -> ArrowBlock.COMPASS_UNRELIABLE
        HeadingStatus.NO_COMPASS -> ArrowBlock.NO_COMPASS
        HeadingStatus.RELIABLE -> null
    }

    /**
     * Magnetic heading of the way the user faces, from a device-to-world rotation matrix
     * (row-major, world axes east, north, up). [quarterTurns] is the display rotation as
     * `Surface.ROTATION_*`, which counts quarter turns.
     *
     * Held flat, that is where the top of the screen points. Held upright, the top points
     * at the sky and says nothing, so the direction the back of the phone faces takes over.
     * Null when neither is usable.
     */
    fun headingFromRotationMatrix(matrix: FloatArray, quarterTurns: Int): Double? {
        val (column, sign) = when (quarterTurns) {
            1 -> 0 to 1.0
            2 -> 1 to -1.0
            3 -> 0 to -1.0
            else -> 1 to 1.0
        }
        val topEast = sign * matrix[column]
        val topNorth = sign * matrix[3 + column]
        val topUp = sign * matrix[6 + column]
        val backEast = -matrix[2].toDouble()
        val backNorth = -matrix[5].toDouble()

        // Blended rather than switched, so the arrow does not jump as the phone is raised.
        val backWeight = ((abs(topUp) - BLEND_START) / (BLEND_END - BLEND_START)).coerceIn(0.0, 1.0)
        val east = topEast * (1 - backWeight) + backEast * backWeight
        val north = topNorth * (1 - backWeight) + backNorth * backWeight
        if (east * east + north * north < MIN_HORIZONTAL_SQUARED) return null
        return normalizeDegrees(Math.toDegrees(atan2(east, north)))
    }

    /** Earth's field is about 25 to 65 microtesla; outside this, metal or a magnet is nearby. */
    fun isPlausibleEarthField(microtesla: Double): Boolean = microtesla in 20.0..75.0

    private const val BLEND_START = 0.6
    private const val BLEND_END = 0.9
    private const val MIN_HORIZONTAL_SQUARED = 0.01
}
