package com.travelingsalesman.agap.core.checkin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.travelingsalesman.agap.BuildConfig
import com.travelingsalesman.agap.R
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import dagger.hilt.android.AndroidEntryPoint
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps AGAP running while a check-in timer is on. Some phones, such as Infinix, do not deliver
 * alarms to an app they have closed. [CheckInAlarmReceiver][com.travelingsalesman.agap.receiver.CheckInAlarmReceiver]
 * still does the work; this only keeps it reachable, and stops by itself when the timer ends.
 */
@AndroidEntryPoint
class CheckInTimerService : Service() {

    @Inject
    lateinit var store: CheckInStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        // Android requires this soon after the start, even if the timer has just ended.
        showInForeground(store.timer.value)
        scope.launch {
            store.timer.collectLatest { timer ->
                if (timer?.isRunning == true) {
                    showInForeground(timer)
                } else {
                    // Android crashes the app if a new start arrives just as the service stops, and
                    // one timer can replace another at once. A new timer cancels this wait.
                    delay(STOP_DELAY_MS)
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val timer = store.timer.value
        showInForeground(timer)
        return if (timer?.isRunning == true) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun showInForeground(timer: CheckInTimer?) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(timer), type)
        } catch (e: RuntimeException) {
            // The alarm is still set, so the timer keeps working on phones that deliver it.
            BleMeshLog.w("CHECK_IN_SERVICE_FOREGROUND_FAILED", error = e)
            stopSelf()
        }
    }

    private fun notification(timer: CheckInTimer?): Notification {
        val text = timer?.let { "Check in by ${DateFormat.getTimeFormat(this).format(Date(it.dueAtMs))}." }
            ?: "Finishing."
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(
                this, NOTIFICATION_ID, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_sos)
            .setContentTitle("Check-in timer is on")
            .setContentText(if (BuildConfig.OFFLINE_TEST) "Offline test. $text" else text)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID, "Check-in timer running", NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Shown while a check-in timer is on" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "agap_check_in_running"
        private const val NOTIFICATION_ID = 2102
        private const val STOP_DELAY_MS = 2_000L

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, CheckInTimerService::class.java))
            } catch (e: RuntimeException) {
                // Android refuses some starts from the background. The alarm is set either way.
                BleMeshLog.w("CHECK_IN_SERVICE_START_REJECTED", error = e)
            }
        }
    }
}
