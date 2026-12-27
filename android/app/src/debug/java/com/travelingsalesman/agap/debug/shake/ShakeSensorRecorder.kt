package com.travelingsalesman.agap.debug.shake

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import com.travelingsalesman.agap.domain.gesture.ShakeDetector
import com.travelingsalesman.agap.domain.gesture.ShakeSensitivity
import java.io.File
import java.io.IOException
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class MovementLabel(val title: String, val fileTag: String) {
    DELIBERATE_SHAKE("Deliberate shake", "deliberate-shake"),
    DOUBLE_WRIST_TWIST("Double wrist twist", "double-wrist-twist"),
    WALKING("Walking", "walking"),
    RUNNING("Running", "running"),
    STAIRS("Stairs", "stairs"),
    JEEPNEY("Jeepney", "jeepney"),
    MOTORCYCLE("Motorcycle", "motorcycle"),
    DROP("Drop", "drop"),
    BAG("Bag", "bag")
}

data class RecorderState(
    val isRecording: Boolean = false,
    val file: File? = null,
    val rowCount: Int = 0,
    val normalShakes: Int = 0,
    val firmShakes: Int = 0,
    val error: String? = null
)

/** Writes raw sensor values to a CSV file. Call [start] and [stop] on the main thread. */
class ShakeSensorRecorder(
    private val sensorManager: SensorManager,
    private val directory: () -> File?
) {
    val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val gyroscope: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    val proximity: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    val hasWakeUpAccelerometer: Boolean =
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true) != null

    private val _state = MutableStateFlow(RecorderState())
    val state: StateFlow<RecorderState> = _state.asStateFlow()

    private var session: Session? = null

    // Kept after stop, so a closing session can publish its totals but never over a newer one.
    @Volatile
    private var latestSession: Session? = null

    fun start(label: MovementLabel) {
        if (_state.value.isRecording) return
        // A session that ended itself on a write error still has a thread to close.
        stop()
        if (accelerometer == null) {
            _state.value = RecorderState(error = "This phone has no accelerometer")
            return
        }
        val newSession = Session(label)
        session = newSession
        latestSession = newSession
        _state.value = RecorderState(isRecording = true)
        newSession.open()
    }

    fun stop() {
        session?.close()
        session = null
        _state.update { it.copy(isRecording = false) }
    }

    /** One recording. Everything except [open] and [close] runs on its own thread. */
    private inner class Session(private val label: MovementLabel) : SensorEventListener {
        private val thread = HandlerThread("shake-recorder").apply { start() }
        private val handler = Handler(thread.looper)
        private val normalDetector = ShakeDetector(ShakeSensitivity.NORMAL)
        private val firmDetector = ShakeDetector(ShakeSensitivity.FIRM)
        private val pendingRows = mutableListOf<Row>()

        private var writer: Writer? = null
        private var startNanos: Long? = null
        private var rowCount = 0
        private var normalShakes = 0
        private var firmShakes = 0

        fun open() {
            handler.post {
                try {
                    val folder = directory() ?: throw IOException("Storage is not available")
                    if (!folder.isDirectory && !folder.mkdirs()) {
                        throw IOException("Could not create the recordings folder")
                    }
                    val time = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
                    val file = File(folder, "${label.fileTag}_$time.csv")
                    writer = file.bufferedWriter().also { it.write("elapsed_ms,sensor,x,y,z\n") }
                    updateState { it.copy(file = file) }

                    if (!register(accelerometer)) {
                        throw IOException("The accelerometer could not be started")
                    }
                    register(gyroscope)
                    register(proximity)
                } catch (error: IOException) {
                    fail(error)
                }
            }
        }

        fun close() {
            handler.post { finish() }
            thread.quitSafely()
        }

        override fun onSensorChanged(event: SensorEvent) {
            if (writer == null) return
            val type = event.sensor.type
            val row = Row(event.timestamp, sensorName(type), event.values.copyOf())
            try {
                if (type == Sensor.TYPE_ACCELEROMETER) {
                    if (startNanos == null) {
                        startNanos = event.timestamp
                        pendingRows.forEach(::write)
                        pendingRows.clear()
                    }
                    detect(event)
                }
                // Elapsed time starts at the first accelerometer sample. Proximity only reports
                // changes, so its earlier first value has to be kept.
                if (startNanos == null) pendingRows += row else write(row)
            } catch (error: IOException) {
                fail(error)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

        private fun register(sensor: Sensor?): Boolean =
            sensor != null &&
                sensorManager.registerListener(this, sensor, SAMPLE_PERIOD_US, handler)

        private fun detect(event: SensorEvent) {
            val (x, y, z) = event.values
            val timestampMs = event.timestamp / NANOS_PER_MS
            val normal = normalDetector.onSample(x, y, z, timestampMs)
            val firm = firmDetector.onSample(x, y, z, timestampMs)
            if (normal) normalShakes++
            if (firm) firmShakes++
            if (normal || firm) publishCounts()
        }

        private fun write(row: Row) {
            val output = writer ?: return
            val elapsedMs = max(0L, row.timestampNanos - (startNanos ?: return)) / NANOS_PER_MS
            val x = row.values.getOrNull(0)?.toString().orEmpty()
            // Proximity has one value. Some phones still fill the rest of the array.
            val hasThreeAxes = row.sensor != PROXIMITY
            val y = if (hasThreeAxes) row.values.getOrNull(1)?.toString().orEmpty() else ""
            val z = if (hasThreeAxes) row.values.getOrNull(2)?.toString().orEmpty() else ""
            output.write("$elapsedMs,${row.sensor},$x,$y,$z\n")
            rowCount++
            if (rowCount % ROWS_PER_UPDATE == 0) publishCounts()
            if (rowCount % ROWS_PER_FLUSH == 0) output.flush()
        }

        private fun finish() {
            sensorManager.unregisterListener(this)
            val output = writer ?: return
            writer = null
            try {
                output.close()
            } catch (error: IOException) {
                updateState { it.copy(error = describe(error)) }
            }
            publishCounts()
        }

        private fun fail(error: IOException) {
            finish()
            updateState { it.copy(isRecording = false, error = describe(error)) }
        }

        private fun updateState(change: (RecorderState) -> RecorderState) {
            if (latestSession === this) _state.update(change)
        }

        private fun publishCounts() {
            updateState {
                it.copy(
                    rowCount = rowCount,
                    normalShakes = normalShakes,
                    firmShakes = firmShakes
                )
            }
        }
    }

    private class Row(val timestampNanos: Long, val sensor: String, val values: FloatArray)

    private fun describe(error: IOException): String =
        "Recording problem: ${error.message ?: "could not write the file"}"

    private fun sensorName(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER -> "accelerometer"
        Sensor.TYPE_GYROSCOPE -> "gyroscope"
        else -> PROXIMITY
    }

    private companion object {
        const val PROXIMITY = "proximity"
        const val SAMPLE_PERIOD_US = 20_000
        const val NANOS_PER_MS = 1_000_000L
        const val ROWS_PER_UPDATE = 50
        const val ROWS_PER_FLUSH = 250
    }
}
