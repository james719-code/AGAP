package com.travelingsalesman.agap.location

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlin.math.abs
import kotlin.math.sqrt
import javax.inject.Inject
import javax.inject.Singleton

enum class HeadingStatus { STARTING, RELIABLE, UNRELIABLE, NO_COMPASS }

data class HeadingReading(
    /** Degrees clockwise from true north, or null before the first reading. */
    val degrees: Double?,
    val status: HeadingStatus
)

/** Which way the phone faces. The sensors run only while a flow is collected. */
@Singleton
class HeadingProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * [displayRotation] returns the current `Surface.ROTATION_*`. [position] is used to
     * correct magnetic north to true north; without one the heading stays magnetic.
     * Both are read on the main thread for every sample, so they must be cheap.
     */
    fun headings(
        displayRotation: () -> Int,
        position: () -> Location?
    ): Flow<HeadingReading> = callbackFlow {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        // Some phones without a magnetometer still offer a rotation vector, but it does
        // not know where north is.
        val magnetometer = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val rotationVector = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        val listener = HeadingListener(displayRotation, position) { trySend(it) }

        fun start(orientationSensor: Sensor?): Boolean {
            if (sensorManager == null || magnetometer == null || orientationSensor == null) return false
            val started =
                sensorManager.registerListener(listener, orientationSensor, SensorManager.SENSOR_DELAY_UI) &&
                    sensorManager.registerListener(listener, magnetometer, SensorManager.SENSOR_DELAY_UI)
            if (!started) sensorManager.unregisterListener(listener)
            return started
        }

        if (!start(rotationVector) && !start(accelerometer)) {
            trySend(HeadingReading(degrees = null, status = HeadingStatus.NO_COMPASS))
        }

        awaitClose { sensorManager?.unregisterListener(listener) }
    }.conflate()
}

private class HeadingListener(
    private val displayRotation: () -> Int,
    private val position: () -> Location?,
    private val emit: (HeadingReading) -> Unit
) : SensorEventListener {
    private val rotationMatrix = FloatArray(9)
    private var gravity: FloatArray? = null
    private var magneticField: FloatArray? = null
    private var magnetometerAccuracy: Int? = null
    private var heading: Double? = null
    private var lastEmitted: HeadingReading? = null
    private var declinationPosition: Location? = null
    private var declinationDegrees = 0.0

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magneticField = lowPass(magneticField, event.values)
                magnetometerAccuracy = event.accuracy
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val smoothedGravity = lowPass(gravity, event.values).also { gravity = it }
                val field = magneticField ?: return
                if (SensorManager.getRotationMatrix(rotationMatrix, null, smoothedGravity, field)) {
                    publish(headingErrorDegrees = null)
                }
            }

            Sensor.TYPE_ROTATION_VECTOR -> {
                // Some Samsung phones throw when given more than four values.
                val vector = event.values.copyOf(minOf(event.values.size, 4))
                SensorManager.getRotationMatrixFromVector(rotationMatrix, vector)
                publish(
                    headingErrorDegrees = event.values.getOrNull(4)
                        ?.takeIf { it >= 0f }
                        ?.let { Math.toDegrees(it.toDouble()) }
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) magnetometerAccuracy = accuracy
    }

    private fun publish(headingErrorDegrees: Double?) {
        val magnetic = BearingMath.headingFromRotationMatrix(rotationMatrix, displayRotation()) ?: return
        val smoothed = BearingMath.smoothDegrees(heading, magnetic + declination(), SMOOTHING)
        heading = smoothed

        val reading = HeadingReading(smoothed, status(headingErrorDegrees))
        val previous = lastEmitted
        val turned = previous?.degrees?.let { abs(BearingMath.angleDifference(it, smoothed)) }
        if (previous == null || previous.status != reading.status ||
            turned == null || turned >= MIN_TURN_DEGREES
        ) {
            lastEmitted = reading
            emit(reading)
        }
    }

    private fun status(headingErrorDegrees: Double?): HeadingStatus {
        val accuracy = magnetometerAccuracy ?: return HeadingStatus.STARTING
        val field = magneticField ?: return HeadingStatus.STARTING
        val strength = sqrt(field.sumOf { it.toDouble() * it })
        val isReliable = accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM &&
            BearingMath.isPlausibleEarthField(strength) &&
            (headingErrorDegrees == null || headingErrorDegrees <= MAX_HEADING_ERROR_DEGREES)
        return if (isReliable) HeadingStatus.RELIABLE else HeadingStatus.UNRELIABLE
    }

    /** Declination barely changes over a few kilometres, so it is not recalculated per sample. */
    private fun declination(): Double {
        val current = position() ?: return declinationDegrees
        val last = declinationPosition
        if (last == null ||
            abs(last.latitude - current.latitude) > DECLINATION_REFRESH_DEGREES ||
            abs(last.longitude - current.longitude) > DECLINATION_REFRESH_DEGREES
        ) {
            declinationPosition = current
            declinationDegrees = GeomagneticField(
                current.latitude.toFloat(),
                current.longitude.toFloat(),
                current.altitude.toFloat(),
                System.currentTimeMillis()
            ).declination.toDouble()
        }
        return declinationDegrees
    }

    private fun lowPass(previous: FloatArray?, next: FloatArray): FloatArray =
        FloatArray(3) { i ->
            if (previous == null) next[i] else previous[i] + (next[i] - previous[i]) * VECTOR_SMOOTHING
        }

    private companion object {
        const val SMOOTHING = 0.3
        const val VECTOR_SMOOTHING = 0.2f
        const val MIN_TURN_DEGREES = 0.5
        const val MAX_HEADING_ERROR_DEGREES = 35.0
        const val DECLINATION_REFRESH_DEGREES = 0.1
    }
}
