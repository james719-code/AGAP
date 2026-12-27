package com.travelingsalesman.agap.core.bluetooth

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** This phone's open SOS, with the last position that got out. */
internal data class ActiveSos(
    val transportToken: String,
    val emergencyType: String,
    val latitude: Double?,
    val longitude: Double?,
    /** Known only while the app keeps running; after a restart the person may have moved. */
    val accuracyMeters: Float?,
    val lastSentAtMs: Long,
    /** The server has the last position, so the mesh does not need to repeat it. */
    val isOnServer: Boolean
)

/**
 * Remembers the open SOS on disk so it can be repeated after the phone restarts, before
 * anyone opens the app. Uses the wall clock because the monotonic clock resets on restart.
 */
@Singleton
class ActiveSosStore internal constructor(private val preferences: SharedPreferences) {

    @Inject
    constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))

    private var liveAccuracy: Pair<String, Float>? = null

    /** Does nothing when this SOS is already stored, so its last position is kept. */
    @Synchronized
    fun start(transportToken: String, emergencyType: String, nowMs: Long = System.currentTimeMillis()) {
        if (preferences.getString(KEY_TOKEN, null) == transportToken) return
        preferences.edit()
            .clear()
            .putString(KEY_TOKEN, transportToken)
            .putString(KEY_TYPE, emergencyType)
            // The SOS itself has just been queued, so the first repeat is a full interval away.
            .putLong(KEY_SENT_AT, nowMs)
            .apply()
    }

    /** Ignored when [transportToken] is no longer the open SOS. */
    @Synchronized
    fun recordSent(
        transportToken: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        isOnServer: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (preferences.getString(KEY_TOKEN, null) != transportToken) return
        liveAccuracy = accuracyMeters?.let { transportToken to it }
        preferences.edit()
            .putLong(KEY_LATITUDE, latitude.toRawBits())
            .putLong(KEY_LONGITUDE, longitude.toRawBits())
            .putLong(KEY_SENT_AT, nowMs)
            .putBoolean(KEY_ON_SERVER, isOnServer)
            .apply()
    }

    /** The same SOS went out again, with whatever position is stored. */
    @Synchronized
    fun recordRepeated(transportToken: String, nowMs: Long = System.currentTimeMillis()) {
        if (preferences.getString(KEY_TOKEN, null) != transportToken) return
        preferences.edit().putLong(KEY_SENT_AT, nowMs).apply()
    }

    @Synchronized
    fun clear() {
        liveAccuracy = null
        preferences.edit().clear().apply()
    }

    @Synchronized
    internal fun active(): ActiveSos? {
        val token = preferences.getString(KEY_TOKEN, null) ?: return null
        val type = preferences.getString(KEY_TYPE, null) ?: return null
        val hasPosition = preferences.contains(KEY_LATITUDE) && preferences.contains(KEY_LONGITUDE)
        return ActiveSos(
            transportToken = token,
            emergencyType = type,
            latitude = if (hasPosition) Double.fromBits(preferences.getLong(KEY_LATITUDE, 0L)) else null,
            longitude = if (hasPosition) Double.fromBits(preferences.getLong(KEY_LONGITUDE, 0L)) else null,
            accuracyMeters = liveAccuracy?.takeIf { it.first == token }?.second,
            lastSentAtMs = preferences.getLong(KEY_SENT_AT, 0L),
            isOnServer = preferences.getBoolean(KEY_ON_SERVER, false)
        )
    }

    private companion object {
        const val FILE_NAME = "active_sos"
        const val KEY_TOKEN = "transport_token"
        const val KEY_TYPE = "emergency_type"
        const val KEY_LATITUDE = "latitude_bits"
        const val KEY_LONGITUDE = "longitude_bits"
        const val KEY_SENT_AT = "last_sent_at_ms"
        const val KEY_ON_SERVER = "on_server"
    }
}
