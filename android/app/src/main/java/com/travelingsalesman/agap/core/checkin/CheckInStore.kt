package com.travelingsalesman.agap.core.checkin

import android.content.Context
import android.content.SharedPreferences
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Keeps the timer on disk, so a restarted phone still knows about it. */
@Singleton
class CheckInStore internal constructor(private val preferences: SharedPreferences?) {

    @Inject
    constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences("check_in_timer", Context.MODE_PRIVATE))

    private val json = Json { ignoreUnknownKeys = true }
    private val _timer = MutableStateFlow(read())
    val timer: StateFlow<CheckInTimer?> = _timer.asStateFlow()

    @Synchronized
    fun set(timer: CheckInTimer?) {
        _timer.value = timer
        val editor = preferences?.edit() ?: return
        if (timer == null) editor.remove(KEY) else editor.putString(KEY, json.encodeToString(timer))
        // Written at once: the process may be stopped right after an alarm.
        editor.commit()
    }

    /** Changes the timer only while it is still the one with [reportUuid]. Returns it as it then stands. */
    @Synchronized
    fun update(reportUuid: String, change: (CheckInTimer) -> CheckInTimer?): CheckInTimer? {
        val current = _timer.value?.takeIf { it.reportUuid == reportUuid } ?: return null
        val next = change(current)
        if (next != current) set(next)
        return next
    }

    private fun read(): CheckInTimer? = try {
        preferences?.getString(KEY, null)?.let { json.decodeFromString<CheckInTimer>(it) }
    } catch (e: IllegalArgumentException) {
        BleMeshLog.e("CHECK_IN_TIMER_UNREADABLE", error = e)
        null
    }

    private companion object {
        const val KEY = "timer"
    }
}
