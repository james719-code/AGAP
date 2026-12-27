package com.travelingsalesman.agap.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.travelingsalesman.agap.core.bluetooth.BleMeshManager
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.EmergencyPreferencesManager
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.TransmissionMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val transmissionMode: TransmissionMode = TransmissionMode.AUTO,
    val vibration: Boolean = true,
    val darkTheme: Boolean = true
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val serverConfigManager: ServerConfigManager,
    private val preferencesManager: EmergencyPreferencesManager,
    private val authTokenManager: AuthTokenManager,
    private val bleMeshManager: BleMeshManager
) : ViewModel() {

    /** Null until the saved values are read, so no switch shows a wrong position first. */
    val uiState: StateFlow<SettingsUiState?> = combine(
        serverConfigManager.transmissionMode,
        preferencesManager.preferences,
        authTokenManager.isDarkMode
    ) { mode, preferences, dark ->
        SettingsUiState(mode, preferences.vibrationAlert, dark)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    fun setTransmissionMode(mode: TransmissionMode) {
        viewModelScope.launch {
            serverConfigManager.setTransmissionMode(mode)
            if (mode != TransmissionMode.FORCE_INTERNET) bleMeshManager.requestImmediateRelayPulse()
        }
    }

    fun setVibration(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.updateVibrationAlert(enabled) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { authTokenManager.setDarkMode(enabled) }
    }
}
