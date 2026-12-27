package com.travelingsalesman.agap.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.checkin.CheckInManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Runs when a check-in reminder, due time or deadline is reached. */
@AndroidEntryPoint
class CheckInAlarmReceiver : BroadcastReceiver() {

    @Inject
    lateinit var checkInManager: CheckInManager

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                // Android stops a receiver that runs for about a minute. A cut-off SOS has a retry alarm.
                withTimeoutOrNull(50_000L) { checkInManager.onAlarm() }
            } catch (e: Exception) {
                BleMeshLog.e("CHECK_IN_ALARM_FAILED", error = e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
