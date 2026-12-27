package com.travelingsalesman.agap.domain.gesture

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShakeDetectorTest {

    @Test
    fun deliberateShake_isDetectedOnceOnEveryAxisAndDiagonal() {
        val diagonal = 1 / sqrt(3.0)
        val axes = listOf(X_AXIS, Y_AXIS, Z_AXIS, Axis(diagonal, diagonal, -diagonal))
        for (axis in axes) {
            val motion = Motion().still(1_000).shake(3_000, axis = axis)
            assertEquals("axis $axis", 1, motion.detections().size)
        }
    }

    @Test
    fun deliberateShake_isDetectedAcrossTypicalSpeeds() {
        for (hertz in listOf(1.5, 2.0, 3.0, 4.0, 5.0)) {
            val motion = Motion().still(1_000).shake(3_500, hertz = hertz)
            assertEquals("$hertz Hz", 1, motion.detections().size)
        }
    }

    @Test
    fun deliberateShake_isDetectedWithJitterySampling() {
        for (seed in 1..20) {
            val random = Random(seed)
            val motion = Motion(stepMs = { random.nextLong(5, 41) }).still(1_000).shake(3_000)
            assertEquals("seed $seed", 1, motion.detections().size)
        }
    }

    @Test
    fun fiveReversalsAreNeeded() {
        // Each half cycle is one movement, and the first movement is not a reversal.
        assertEquals(0, Motion().still(1_000).shake(halfCycles(5)).still(1_000).detections().size)
        assertEquals(1, Motion().still(1_000).shake(halfCycles(6)).still(1_000).detections().size)
    }

    @Test
    fun shortBurstsWithPausesDoNotAddUp() {
        val motion = Motion().still(1_000)
        repeat(4) { motion.shake(halfCycles(3)).still(800) }
        assertEquals(0, motion.detections().size)
    }

    @Test
    fun slowSwinging_isIgnored() {
        assertEquals(0, Motion().still(1_000).shake(10_000, hertz = 0.6).detections().size)
    }

    @Test
    fun fastVibration_isIgnored() {
        assertEquals(0, Motion().still(1_000).shake(10_000, hertz = 10.0).detections().size)
    }

    @Test
    fun weakShaking_isIgnored() {
        assertEquals(0, Motion().still(1_000).shake(5_000, amplitude = 15.0).detections().size)
    }

    @Test
    fun walkingAndRunning_areIgnored() {
        assertEquals(0, Motion().walk(60_000).detections().size)
        assertEquals(0, Motion().run(60_000).detections().size)
    }

    @Test
    fun singleDrop_isIgnored() {
        assertEquals(0, Motion().still(1_000).drop().still(2_000).detections().size)
    }

    @Test
    fun longRoughRide_cannotDoBothSteps() {
        val detector = ShakeDetector()
        val motion = Motion().still(1_000).shake(3_000)
        val first = motion.detections(detector).single()
        detector.requireCalmAfter(first + BUZZ_MS)

        motion.clear()
        assertEquals(0, motion.shake(15_000).detections(detector).size)
    }

    @Test
    fun longRoughRide_isOneDetectionEvenIfCallerNeverReportsTheBuzz() {
        assertEquals(1, Motion().still(1_000).shake(20_000).detections().size)
    }

    @Test
    fun secondShake_countsAfterEnoughCalm() {
        assertEquals(1, secondShakeDetections { still(1_200) })
    }

    @Test
    fun secondShake_countsAfterWalking() {
        assertEquals(1, secondShakeDetections { walk(2_000) })
    }

    @Test
    fun secondShake_isIgnoredAfterTooShortAPause() {
        assertEquals(0, secondShakeDetections { still(600) })
    }

    @Test
    fun calmBeforeTheBuzzEnds_doesNotCount() {
        val detector = ShakeDetector()
        val motion = Motion().still(1_000).shake(1_000)
        assertEquals(1, motion.detections(detector).size)
        detector.requireCalmAfter(motion.nowMs + 1_000)

        motion.clear()
        assertEquals(0, motion.still(1_500).shake(3_000).detections(detector).size)
    }

    @Test
    fun cooldown_ignoresShakesForThirtySeconds() {
        val detector = ShakeDetector()
        val motion = Motion().still(1_000)
        motion.detections(detector)
        detector.startCooldown(motion.nowMs)

        motion.clear()
        motion.still(2_000).shake(3_000).still(20_000).shake(3_000)
        assertEquals(0, motion.detections(detector).size)

        motion.clear()
        assertEquals(1, motion.still(3_000).shake(3_000).detections(detector).size)
    }

    @Test
    fun reset_clearsCooldown() {
        val detector = ShakeDetector()
        detector.startCooldown(0)
        detector.reset()
        assertEquals(1, Motion().still(1_000).shake(3_000).detections(detector).size)
    }

    @Test
    fun firm_needsAHarderShakeThanNormal() {
        val medium = Motion().still(1_000).shake(3_000, amplitude = 24.0)
        assertEquals(1, medium.detections(ShakeDetector(ShakeSensitivity.NORMAL)).size)
        assertEquals(0, medium.detections(ShakeDetector(ShakeSensitivity.FIRM)).size)

        val hard = Motion().still(1_000).shake(3_000, amplitude = 35.0)
        assertEquals(1, hard.detections(ShakeDetector(ShakeSensitivity.FIRM)).size)
    }

    @Test
    fun gapInSamples_startsThePatternAgain() {
        val split = Motion().still(1_000).shake(halfCycles(4)).gap(500).shake(halfCycles(4))
        assertEquals(0, split.detections().size)

        val recovered = Motion().still(1_000).shake(halfCycles(4)).gap(60_000)
            .still(500).shake(3_000)
        assertEquals(1, recovered.detections().size)
    }

    @Test
    fun gapInSamples_doesNotCountAsCalm() {
        assertEquals(0, secondShakeDetections { gap(5_000) })
    }

    @Test
    fun lateAndRepeatedSamples_areIgnored() {
        val motion = Motion().still(1_000).shake(3_000)
        val expected = motion.detections()

        val detector = ShakeDetector()
        val actual = motion.samples.filter { sample ->
            val detected = detector.feed(sample)
            assertFalse(detector.onSample(-90f, 90f, 90f, sample.timeMs))
            assertFalse(detector.onSample(90f, -90f, 90f, sample.timeMs - 30))
            detected
        }.map { it.timeMs }
        assertEquals(expected, actual)
    }

    @Test
    fun invalidValues_areIgnored() {
        val motion = Motion().still(1_000).shake(3_000)
        val detector = ShakeDetector()
        var detections = 0
        for (sample in motion.samples) {
            assertFalse(detector.onSample(Float.NaN, 0f, 0f, sample.timeMs - 1))
            assertFalse(detector.onSample(0f, Float.POSITIVE_INFINITY, 0f, sample.timeMs - 1))
            assertFalse(detector.onSample(0f, 0f, -Float.MAX_VALUE, sample.timeMs - 1))
            if (detector.feed(sample)) detections++
        }
        assertEquals(1, detections)
    }

    @Test
    fun detection_happensWithinThePatternWindow() {
        val start = Motion().still(1_000)
        val shakeStartMs = start.nowMs
        val detectedMs = start.shake(3_000).detections().single()
        assertTrue(detectedMs - shakeStartMs <= ShakeDetector.PATTERN_WINDOW_MS)
    }

    /** Shakes once, reports the buzz, runs [between], shakes again and counts the second shake. */
    private fun secondShakeDetections(between: Motion.() -> Unit): Int {
        val detector = ShakeDetector()
        val motion = Motion().still(1_000).shake(1_000)
        assertEquals(1, motion.detections(detector).size)
        detector.requireCalmAfter(motion.nowMs)

        motion.clear()
        motion.between()
        return motion.shake(3_000).detections(detector).size
    }

    private fun halfCycles(count: Int, hertz: Double = SHAKE_HERTZ): Long =
        (count * 500 / hertz).toLong()

    private data class Sample(val timeMs: Long, val x: Double, val y: Double, val z: Double)

    private data class Axis(val x: Double, val y: Double, val z: Double)

    private fun ShakeDetector.feed(sample: Sample): Boolean =
        onSample(sample.x.toFloat(), sample.y.toFloat(), sample.z.toFloat(), sample.timeMs)

    private fun Motion.detections(detector: ShakeDetector = ShakeDetector()): List<Long> =
        samples.filter { detector.feed(it) }.map { it.timeMs }

    /** Builds a continuous signal, 50 Hz by default, for a phone lying face up. */
    private class Motion(private val stepMs: () -> Long = { 20L }) {
        val samples = mutableListOf<Sample>()
        var nowMs = 10_000L
            private set

        fun clear() = samples.clear()

        fun gap(durationMs: Long) = apply { nowMs += durationMs }

        fun still(durationMs: Long) = add(durationMs) { Axis(0.0, 0.0, 0.0) }

        fun shake(
            durationMs: Long,
            hertz: Double = SHAKE_HERTZ,
            amplitude: Double = 30.0,
            axis: Axis = X_AXIS
        ) = add(durationMs) { seconds ->
            val value = amplitude * wave(hertz, seconds)
            Axis(axis.x * value, axis.y * value, axis.z * value)
        }

        fun walk(durationMs: Long) = add(durationMs) { seconds ->
            Axis(
                2 * wave(1.0, seconds),
                1.5 * wave(2.0, seconds),
                6 * wave(2.0, seconds) + 2 * wave(4.0, seconds)
            )
        }

        /** Hard upward foot strikes with a weaker fall between them. */
        fun run(durationMs: Long) = add(durationMs) { seconds ->
            val stride = wave(2.8, seconds)
            Axis(5 * wave(1.4, seconds), 0.0, if (stride > 0) 26 * stride else 9 * stride)
        }

        /** Free fall, one hard impact, then ringing. */
        fun drop() = apply {
            add(400) { Axis(0.0, 0.0, -GRAVITY) }
            for (impact in listOf(120.0, -60.0, 35.0, -25.0)) {
                add(1) { Axis(0.0, 0.0, impact) }
            }
        }

        private fun add(durationMs: Long, linear: (seconds: Double) -> Axis) = apply {
            val startMs = nowMs
            while (nowMs < startMs + durationMs) {
                val value = linear((nowMs - startMs) / 1_000.0)
                samples += Sample(nowMs, value.x, value.y, value.z + GRAVITY)
                nowMs += stepMs()
            }
        }

        private fun wave(hertz: Double, seconds: Double) = sin(2 * PI * hertz * seconds)
    }

    private companion object {
        const val GRAVITY = 9.81
        const val SHAKE_HERTZ = 3.0
        const val BUZZ_MS = 400L
        val X_AXIS = Axis(1.0, 0.0, 0.0)
        val Y_AXIS = Axis(0.0, 1.0, 0.0)
        val Z_AXIS = Axis(0.0, 0.0, 1.0)
    }
}
