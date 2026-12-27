package com.travelingsalesman.agap.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.preferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "emergency_preferences")

data class EmergencyPreferences(
    val vibrationAlert: Boolean = true
)

@Singleton
class EmergencyPreferencesManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private val KEY_VIBRATION_ALERT = booleanPreferencesKey("vibration_alert")
    }

    val preferences: Flow<EmergencyPreferences> = context.preferencesDataStore.data.map { prefs ->
        EmergencyPreferences(
            vibrationAlert = prefs[KEY_VIBRATION_ALERT] ?: true
        )
    }

    suspend fun updateVibrationAlert(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_VIBRATION_ALERT] = enabled }
    }
}
