package com.travelingsalesman.agap.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class BearingMathTest {
    @Test
    fun bearingPointsAlongTheCompass() {
        assertEquals(0.0, BearingMath.bearingDegrees(13.0, 123.0, 13.1, 123.0), 0.1)
        assertEquals(90.0, BearingMath.bearingDegrees(13.0, 123.0, 13.0, 123.1), 0.1)
        assertEquals(180.0, BearingMath.bearingDegrees(13.0, 123.0, 12.9, 123.0), 0.1)
        assertEquals(270.0, BearingMath.bearingDegrees(13.0, 123.0, 13.0, 122.9), 0.1)
    }

    @Test
    fun bearingCrossesTheDateLineTheShortWay() {
        assertEquals(90.0, BearingMath.bearingDegrees(0.0, 179.9, 0.0, -179.9), 0.1)
    }

    @Test
    fun normalizeWrapsIntoOneTurn() {
        assertEquals(0.0, BearingMath.normalizeDegrees(360.0), 0.0)
        assertEquals(350.0, BearingMath.normalizeDegrees(-10.0), 1e-9)
        assertEquals(10.0, BearingMath.normalizeDegrees(730.0), 1e-9)
        assertTrue(BearingMath.normalizeDegrees(-1e-20) < 360.0)
    }

    @Test
    fun angleDifferenceTakesTheShortWayAcrossNorth() {
        assertEquals(20.0, BearingMath.angleDifference(350.0, 10.0), 1e-9)
        assertEquals(-20.0, BearingMath.angleDifference(10.0, 350.0), 1e-9)
        assertEquals(180.0, BearingMath.angleDifference(0.0, 180.0), 1e-9)
    }

    @Test
    fun smoothingCrossesNorthWithoutSwingingSouth() {
        assertEquals(0.0, BearingMath.smoothDegrees(350.0, 10.0, 0.5), 1e-9)
        assertEquals(355.0, BearingMath.smoothDegrees(5.0, 345.0, 0.5), 1e-9)
        assertEquals(355.0, BearingMath.smoothDegrees(null, -5.0, 0.5), 1e-9)
    }

    @Test
    fun compassNamesAreCentredOnEachPoint() {
        assertEquals("north", BearingMath.compassName(0.0))
        assertEquals("north", BearingMath.compassName(359.0))
        assertEquals("north", BearingMath.compassName(337.6))
        assertEquals("northwest", BearingMath.compassName(337.4))
        assertEquals("northeast", BearingMath.compassName(45.0))
        assertEquals("southwest", BearingMath.compassName(-135.0))
    }

    @Test
    fun unknownAccuracyIsPoorNotPerfect() {
        assertEquals(BearingMath.UNKNOWN_ACCURACY_METERS, BearingMath.effectiveAccuracy(0.0), 0.0)
        assertEquals(BearingMath.UNKNOWN_ACCURACY_METERS, BearingMath.effectiveAccuracy(null), 0.0)
        assertEquals(BearingMath.UNKNOWN_ACCURACY_METERS, BearingMath.effectiveAccuracy(Double.NaN), 0.0)
        assertEquals(8.0, BearingMath.effectiveAccuracy(8.0), 0.0)
    }

    @Test
    fun arrowNeedsBothPositionsAndMoreDistanceThanError() {
        assertEquals(
            ArrowBlock.INCIDENT_POSITION_MISSING,
            BearingMath.positionBlock(false, true, null, 20.0)
        )
        assertEquals(
            ArrowBlock.RESPONDER_POSITION_MISSING,
            BearingMath.positionBlock(true, false, null, 20.0)
        )
        assertEquals(ArrowBlock.WITHIN_GPS_ERROR, BearingMath.positionBlock(true, true, 20.0, 20.0))
        assertNull(BearingMath.positionBlock(true, true, 21.0, 20.0))
    }

    @Test
    fun arrowNeedsAReliableCompass() {
        assertNull(BearingMath.compassBlock(HeadingStatus.RELIABLE))
        assertEquals(ArrowBlock.COMPASS_STARTING, BearingMath.compassBlock(HeadingStatus.STARTING))
        assertEquals(ArrowBlock.COMPASS_UNRELIABLE, BearingMath.compassBlock(HeadingStatus.UNRELIABLE))
        assertEquals(ArrowBlock.NO_COMPASS, BearingMath.compassBlock(HeadingStatus.NO_COMPASS))
    }

    @Test
    fun headingIgnoresHowFarThePhoneIsTiltedUp() {
        for (heading in listOf(0.0, 45.0, 200.0, 359.0)) {
            for (tilt in 0..90 step 10) {
                val result = BearingMath.headingFromRotationMatrix(deviceFacing(heading, tilt.toDouble()), 0)
                assertNotNull("tilt $tilt", result)
                assertEquals("tilt $tilt", 0.0, BearingMath.angleDifference(heading, result!!), 0.01)
            }
        }
    }

    @Test
    fun headingFollowsTheDisplayRotation() {
        // Flat, with the phone's own top edge pointing north.
        val matrix = deviceFacing(0.0, 0.0)
        assertEquals(0.0, BearingMath.headingFromRotationMatrix(matrix, 0)!!, 0.01)
        assertEquals(90.0, BearingMath.headingFromRotationMatrix(matrix, 1)!!, 0.01)
        assertEquals(180.0, BearingMath.headingFromRotationMatrix(matrix, 2)!!, 0.01)
        assertEquals(270.0, BearingMath.headingFromRotationMatrix(matrix, 3)!!, 0.01)
    }

    @Test
    fun nearbyMetalMakesTheFieldImplausible() {
        assertTrue(BearingMath.isPlausibleEarthField(40.0))
        assertFalse(BearingMath.isPlausibleEarthField(5.0))
        assertFalse(BearingMath.isPlausibleEarthField(200.0))
    }

    /** Device-to-world matrix for a phone facing [heading], raised [tilt] degrees from flat. */
    private fun deviceFacing(heading: Double, tilt: Double): FloatArray {
        val h = Math.toRadians(heading)
        val t = Math.toRadians(tilt)
        val right = doubleArrayOf(cos(h), -sin(h), 0.0)
        val top = doubleArrayOf(sin(h) * cos(t), cos(h) * cos(t), sin(t))
        val screen = doubleArrayOf(-sin(h) * sin(t), -cos(h) * sin(t), cos(t))
        return FloatArray(9) { i ->
            val row = i / 3
            listOf(right, top, screen)[i % 3][row].toFloat()
        }
    }
}
