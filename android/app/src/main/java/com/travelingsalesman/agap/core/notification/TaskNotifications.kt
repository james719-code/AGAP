package com.travelingsalesman.agap.core.notification

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.travelingsalesman.agap.MainActivity
import com.travelingsalesman.agap.R
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import timber.log.Timber

/** Rings when a responder's unit gets a task. */
interface TaskNotifications {
    fun ring(task: NotificationEntity)
    fun clear()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TaskNotificationsModule {
    @Binds
    abstract fun bindTaskNotifications(impl: AndroidTaskNotifications): TaskNotifications
}

class AndroidTaskNotifications @Inject constructor(
    @ApplicationContext private val context: Context
) : TaskNotifications {
    private val manager = NotificationManagerCompat.from(context)

    /** Never throws: a phone that can't show this must still list the task. */
    @SuppressLint("MissingPermission")
    override fun ring(task: NotificationEntity) {
        runCatching {
            createChannel()
            val open = PendingIntent.getActivity(
                context, task.id.toInt(), MainActivity.openTask(context, task),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tile_sos)
                .setContentTitle(task.title)
                .setContentText(task.message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(task.message))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setWhen(task.createdAt)
                .setShowWhen(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setDefaults(Notification.DEFAULT_ALL)
                .setGroup(TAG)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            manager.notify(TAG, task.id.toInt(), notification.build())
            // Android bundles notifications without such a group summary, and a tap on its bundle only opens the home page.
            manager.notify(TAG, SUMMARY_ID, notification.setGroupSummary(true).build())
        }.onFailure { Timber.w(it, "Could not ring for a task") }
    }

    /** Takes all tasks out of the phone's notifications. */
    override fun clear() {
        manager.activeNotifications.filter { it.tag == TAG }.forEach { manager.cancel(TAG, it.id) }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "New tasks", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Rings when your unit is sent to an incident"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "agap_tasks"
        const val TAG = "task"

        /** The IDs of tasks start at 1. */
        private const val SUMMARY_ID = 0
    }
}
