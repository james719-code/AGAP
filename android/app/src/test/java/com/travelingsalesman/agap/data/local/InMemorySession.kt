package com.travelingsalesman.agap.data.local

import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.travelingsalesman.agap.core.util.DeviceIdProvider
import com.travelingsalesman.agap.data.remote.dto.UserDto
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow

/** Nobody is signed in yet. */
internal fun inMemorySession() = AuthTokenManager(
    preferences = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
            transform(data.value).also { data.value = it }
    },
    deviceIdProvider = DeviceIdProvider(object : ContextWrapper(null) {
        override fun getSharedPreferences(name: String?, mode: Int) =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, _, _ -> "DEV-TEST" } as SharedPreferences
    })
)

internal suspend fun AuthTokenManager.signIn(role: String = "RESPONDER", token: String = "token") =
    saveAuthSession(token, UserDto(id = 9L, username = "ana", role = role))
