package com.travelingsalesman.agap.debug.shake

import android.hardware.SensorManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import com.travelingsalesman.agap.ui.theme.AgapSpacing

/** Debug builds only. Records raw sensor values for tuning ShakeDetector; it cannot send an SOS. */
class ShakeRecorderActivity : ComponentActivity() {

    private lateinit var recorder: ShakeSensorRecorder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        recorder = ShakeSensorRecorder(
            sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager,
            directory = { getExternalFilesDir(RECORDINGS_FOLDER) }
        )

        setContent {
            AGAPTheme {
                val state by recorder.state.collectAsStateWithLifecycle()
                LaunchedEffect(state.isRecording) { keepScreenOn(state.isRecording) }
                RecorderScreen(
                    recorder = recorder,
                    state = state,
                    onStart = recorder::start,
                    onStop = recorder::stop
                )
            }
        }
    }

    // Android withholds sensor data from background apps, so a hidden recording would have holes.
    override fun onStop() {
        recorder.stop()
        super.onStop()
    }

    override fun onDestroy() {
        recorder.stop()
        super.onDestroy()
    }

    private fun keepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private companion object {
        const val RECORDINGS_FOLDER = "shake-recordings"
    }
}

@Composable
private fun RecorderScreen(
    recorder: ShakeSensorRecorder,
    state: RecorderState,
    onStart: (MovementLabel) -> Unit,
    onStop: () -> Unit
) {
    var label by rememberSaveable { mutableStateOf(MovementLabel.DELIBERATE_SHAKE) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(AgapSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)
        ) {
            Text("AGAP Shake Recorder", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Saves movement sensor values only. It never sends an SOS. " +
                    "Recording stops if you leave this screen or turn the screen off.",
                style = MaterialTheme.typography.bodyMedium
            )

            Button(
                onClick = { if (state.isRecording) onStop() else onStart(label) },
                enabled = recorder.accelerometer != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isRecording) "Stop recording" else "Start recording")
            }

            Text("Shakes detected, Normal: ${state.normalShakes}")
            Text("Shakes detected, Firm: ${state.firmShakes}")
            Text("Rows recorded: ${state.rowCount}")
            state.file?.let {
                Text("File: ${it.absolutePath}", style = MaterialTheme.typography.bodySmall)
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Text("Movement", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                MovementLabel.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = option == label,
                                enabled = !state.isRecording,
                                role = Role.RadioButton,
                                onClick = { label = option }
                            )
                            .padding(vertical = AgapSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
                    ) {
                        RadioButton(
                            selected = option == label,
                            onClick = null,
                            enabled = !state.isRecording
                        )
                        Text(option.title)
                    }
                }
            }

            SensorInfo(recorder)
        }
    }
}

@Composable
private fun SensorInfo(recorder: ShakeSensorRecorder) {
    Text("Sensors", style = MaterialTheme.typography.titleMedium)
    val accelerometer = recorder.accelerometer
    if (accelerometer == null) {
        Text("Accelerometer: missing", color = MaterialTheme.colorScheme.error)
    } else {
        Text("Accelerometer: ${accelerometer.name}")
        Text("Maximum range: ${accelerometer.maximumRange} m/s²")
        Text("The recorded one is a wake-up sensor: ${yesNo(accelerometer.isWakeUpSensor)}")
        Text("Phone has a wake-up accelerometer: ${yesNo(recorder.hasWakeUpAccelerometer)}")
    }
    Text("Gyroscope: ${yesNo(recorder.gyroscope != null)}")
    Text("Proximity: ${yesNo(recorder.proximity != null)}")
}

private fun yesNo(value: Boolean) = if (value) "yes" else "no"
