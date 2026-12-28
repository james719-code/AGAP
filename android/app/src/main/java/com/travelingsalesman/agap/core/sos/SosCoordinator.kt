package com.travelingsalesman.agap.core.sos

import android.os.SystemClock
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.data.local.AppSession
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.domain.model.LocationSource
import com.travelingsalesman.agap.location.EmergencyLocationFix
import com.travelingsalesman.agap.location.LocationRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SosAlertState(
    /** Non-null while the person is being asked which emergency it is. */
    val pickerSecondsRemaining: Int? = null,
    /** Non-null during the cancel window. */
    val countdown: SosCountdownUiState? = null,
    val isSending: Boolean = false,
    val message: String? = null
) {
    val isBusy: Boolean get() = pickerSecondsRemaining != null || countdown != null || isSending
}

/**
 * The single path to an SOS for every trigger: joystick, tile and, later, shake. It outlives
 * any screen, and allows only one SOS to be pending at a time.
 */
@Singleton
class SosCoordinator internal constructor(
    private val session: suspend () -> AppSession,
    private val findLocation: suspend () -> EmergencyLocationFix,
    private val send: suspend (code: String, label: String, fix: EmergencyLocationFix) -> String,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val tickMs: Long = 100L
) {
    @Inject
    constructor(
        authTokenManager: AuthTokenManager,
        locationRepository: LocationRepository,
        sender: SosSender
    ) : this(
        session = { authTokenManager.appSession.first() },
        findLocation = { locationRepository.getBoundedLocationFix(LOCATION_TIMEOUT_MS) },
        send = sender::send,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        clock = SystemClock::elapsedRealtime
    )

    private val _state = MutableStateFlow(SosAlertState())
    val state: StateFlow<SosAlertState> = _state.asStateFlow()

    private val countdown = SosCountdown()
    private var countdownLabel = ""
    private var ticker: Job? = null
    private var pickerDeadline = 0L
    private var locationFix: Deferred<EmergencyLocationFix>? = null

    /** Asks which emergency it is. Nothing is sent if the person does not choose in time. */
    fun requestPicker(timeoutMs: Long = PICKER_TIMEOUT_MS) {
        scope.launch {
            val current = session()
            if (current.isAuthenticated && current.role.equals("CITIZEN", ignoreCase = true)) {
                openPicker(timeoutMs)
            } else {
                showMessage("Sign in with a citizen account to send an SOS.")
            }
        }
    }

    @Synchronized
    private fun openPicker(timeoutMs: Long) {
        if (_state.value.isBusy) return
        pickerDeadline = clock() + timeoutMs
        _state.update { it.copy(pickerSecondsRemaining = secondsUntil(pickerDeadline), message = null) }
        startLocationLookup()
        ticker = scope.launch {
            while (tickPicker()) delay(tickMs)
        }
    }

    /** Gives someone who is busy with the list of types at least 15 more seconds. */
    @Synchronized
    fun keepPickerOpen() {
        if (_state.value.pickerSecondsRemaining == null) return
        pickerDeadline = maxOf(pickerDeadline, clock() + PICKER_TIMEOUT_MS)
        _state.update { it.copy(pickerSecondsRemaining = secondsUntil(pickerDeadline)) }
    }

    /** Opens the cancel window. Ignored while another SOS is counting down or being sent. */
    @Synchronized
    fun startCountdown(emergencyCode: String, label: String): Boolean {
        val code = emergencyCode.trim().uppercase()
        if (code.isEmpty() || _state.value.isSending || !countdown.start(code, clock())) return false
        ticker?.cancel()
        countdownLabel = label
        publishCountdown(code)
        // Use the cancel window to get a live fix, so the alert is not held up afterwards.
        startLocationLookup()
        ticker = scope.launch {
            while (tickCountdown(code)) delay(tickMs)
        }
        return true
    }

    /** Closes the picker or stops the countdown. An SOS that is already being sent is not affected. */
    @Synchronized
    fun cancel() {
        val wasChoosing = _state.value.pickerSecondsRemaining != null
        val cancelled = countdown.cancel()
        if (!wasChoosing && cancelled == null) return
        BleMeshLog.i("SOS_CANCELLED", "emergency" to (cancelled ?: "not chosen"))
        close("SOS cancelled. Nothing was sent.")
    }

    @Synchronized
    fun sendNow() {
        countdown.sendNow()?.let(::dispatch)
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun showMessage(message: String) = _state.update { it.copy(message = message) }

    @Synchronized
    private fun tickPicker(): Boolean {
        // Choosing a type or cancelling may have won the race against this tick.
        if (_state.value.pickerSecondsRemaining == null) return false
        if (clock() >= pickerDeadline) {
            close("No emergency was chosen. Nothing was sent.")
            return false
        }
        _state.update { it.copy(pickerSecondsRemaining = secondsUntil(pickerDeadline)) }
        return true
    }

    @Synchronized
    private fun tickCountdown(code: String): Boolean {
        countdown.dueCode(clock())?.let {
            dispatch(it)
            return false
        }
        if (!countdown.isPending) return false
        publishCountdown(code)
        return true
    }

    /** Callers hold the lock. */
    private fun dispatch(code: String) {
        val label = countdownLabel
        val pendingFix = locationFix
        locationFix = null
        _state.update { it.copy(pickerSecondsRemaining = null, countdown = null, isSending = true, message = null) }
        scope.launch {
            val message = try {
                if (session().isAuthenticated) {
                    send(code, label, pendingFix?.await() ?: NO_FIX)
                } else {
                    "SOS not sent. You are signed out."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BleMeshLog.e("SOS_DISPATCH_CRASHED", "emergency" to code, error = e)
                "SOS could not be sent. Try again or call 911."
            }
            _state.update { it.copy(isSending = false, message = message) }
        }
    }

    private fun close(message: String) {
        ticker?.cancel()
        locationFix?.cancel()
        locationFix = null
        _state.update { it.copy(pickerSecondsRemaining = null, countdown = null, message = message) }
    }

    private fun startLocationLookup() {
        locationFix?.cancel()
        locationFix = scope.async {
            try {
                findLocation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NO_FIX
            }
        }
    }

    private fun publishCountdown(code: String) {
        val now = clock()
        _state.update {
            it.copy(
                pickerSecondsRemaining = null,
                message = null,
                countdown = SosCountdownUiState(
                    emergencyCode = code,
                    emergencyLabel = countdownLabel,
                    secondsRemaining = countdown.secondsRemaining(now),
                    progress = countdown.progress(now)
                )
            )
        }
    }

    private fun secondsUntil(deadline: Long): Int =
        ceil((deadline - clock()) / 1000.0).toInt().coerceAtLeast(1)

    companion object {
        const val PICKER_TIMEOUT_MS = 15_000L

        /** The app may still have to start before the picker can be seen. */
        const val TILE_PICKER_TIMEOUT_MS = 30_000L
        private const val LOCATION_TIMEOUT_MS = 5_000L

        private val NO_FIX = EmergencyLocationFix(
            source = LocationSource.UNKNOWN,
            latitude = null,
            longitude = null,
            accuracyMeters = null,
            timestampMillis = null
        )
    }
}
