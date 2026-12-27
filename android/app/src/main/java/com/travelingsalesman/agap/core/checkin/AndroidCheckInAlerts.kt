package com.travelingsalesman.agap.core.checkin

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.travelingsalesman.agap.BuildConfig
import com.travelingsalesman.agap.R
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.receiver.CheckInAlarmReceiver
import com.travelingsalesman.agap.worker.CheckInSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidCheckInAlerts @Inject constructor(
    @ApplicationContext private val context: Context
) : CheckInAlerts {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Without this permission Android may run an alarm late. See [inexactAlarmAt]. */
    fun canBeExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    fun canNotify(): Boolean {
        val manager = NotificationManagerCompat.from(context)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    override fun setAlarm(atMs: Long) {
        // Some phones block alarms for an app that is not running, so it must stay running.
        CheckInTimerService.start(context)
        val intent = alarmIntent()
        try {
            if (canBeExact()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, intent)
                return
            }
        } catch (e: SecurityException) {
            BleMeshLog.w("CHECK_IN_EXACT_ALARM_DENIED", error = e)
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, inexactAlarmAt(System.currentTimeMillis(), atMs), intent)
    }

    override fun cancelAlarm() = alarms.cancel(alarmIntent())

    override fun showReminder(timer: CheckInTimer) = notify(
        title = "Check in by ${clockTime(timer.dueAtMs)}",
        text = "Open AGAP to say you are safe or add more time.",
        isOngoing = false
    )

    override fun showDue(timer: CheckInTimer) = notify(
        title = "Are you safe? Check in now",
        text = "AGAP sends an SOS at ${clockTime(timer.raiseAtMs)} unless you check in.",
        isOngoing = true
    )

    override fun showRaised(message: String) = notify(title = "Missed check-in", text = message, isOngoing = false)

    override fun clearNotification() = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    override fun retrySyncWhenOnline() = CheckInSyncWorker.enqueue(context)

    private fun clockTime(timeMs: Long): String = DateFormat.getTimeFormat(context).format(Date(timeMs))

    private fun notify(title: String, text: String, isOngoing: Boolean) {
        createChannel()
        // Opens the app rather than checking in directly, so a locked phone must be unlocked first.
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(
                context, NOTIFICATION_ID, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        val shownText = if (BuildConfig.OFFLINE_TEST) "Offline test. $text" else text
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_sos)
            .setContentTitle(title)
            .setContentText(shownText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(shownText))
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(isOngoing)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            BleMeshLog.w("CHECK_IN_NOTIFICATION_DENIED", error = e)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "Check-in timer", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Reminders to check in before AGAP sends an SOS"
            enableVibration(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, CheckInAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private companion object {
        const val CHANNEL_ID = "agap_check_in"
        const val NOTIFICATION_ID = 2101
    }
}

/**
 * When to wake for an inexact alarm wanted at [atMs]. Android may run one late by three quarters
 * of the wait, which is 45 minutes for an hour. So a long wait is split: the phone wakes early
 * enough that even a late alarm comes before [atMs], and then sets the next one.
 */
internal fun inexactAlarmAt(nowMs: Long, atMs: Long): Long {
    val waitMs = atMs - nowMs
    return if (waitMs <= FINAL_WAIT_MS) atMs else nowMs + waitMs * 4 / 7
}

private const val FINAL_WAIT_MS = 12 * 60_000L
