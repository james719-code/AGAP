package com.travelingsalesman.agap.ui.screens.checkin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.travelingsalesman.agap.core.checkin.AndroidCheckInAlerts
import com.travelingsalesman.agap.core.checkin.CheckInManager
import com.travelingsalesman.agap.core.checkin.CheckInResult
import com.travelingsalesman.agap.core.checkin.CheckInTimer
import com.travelingsalesman.agap.data.repository.EmergencyTypeRepository
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.components.toEmergencyTypeOptions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CheckInUiState(
    val isBusy: Boolean = false,
    val message: String? = null,
    val canBeExact: Boolean = true,
    val canNotify: Boolean = true
)

@HiltViewModel
class CheckInViewModel @Inject constructor(
    private val manager: CheckInManager,
    private val alerts: AndroidCheckInAlerts,
    emergencyTypeRepository: EmergencyTypeRepository
) : ViewModel() {
    val timer: StateFlow<CheckInTimer?> = manager.timer

    val emergencyTypes: StateFlow<List<EmergencyTypeOption>> = emergencyTypeRepository.getActiveEmergencyTypesFlow()
        .map { it.toEmergencyTypeOptions() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), defaultEmergencyTypeOptions())

    private val _uiState = MutableStateFlow(CheckInUiState())
    val uiState: StateFlow<CheckInUiState> = _uiState.asStateFlow()

    /** The person may have changed these in Settings. */
    fun refreshAccess() {
        _uiState.update { it.copy(canBeExact = alerts.canBeExact(), canNotify = alerts.canNotify()) }
    }

    fun arm(dueAtMs: Long, emergencyType: String, note: String) =
        run("Timer started.") { manager.arm(dueAtMs, emergencyType, note) }

    fun checkIn() = run("You are checked in.") { manager.checkIn() }

    fun extend(byMs: Long) = run("Time added.") { manager.extend(byMs) }

    fun dismissRaised() = manager.dismissRaised()

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private fun run(success: String, action: suspend () -> CheckInResult) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                val message = when (action()) {
                    CheckInResult.DONE -> success
                    CheckInResult.INVALID_TIME -> "Choose a time between 10 minutes and 24 hours from now."
                    CheckInResult.ALREADY_ACTIVE -> "You already have a check-in timer."
                    CheckInResult.SOS_ALREADY_SENT -> "Your SOS was already sent. It stays open."
                }
                _uiState.update { it.copy(message = message) }
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }
}
