package com.travelingsalesman.agap

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.travelingsalesman.agap.core.notification.AndroidTaskNotifications
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

/**
 * Uses the phone like a person does. The tasks come in through Firebase's own receiver, so only the way from
 * Google to the phone is left out.
 */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
class TaskNotificationTest {
    private val phone = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)

    /** The app remembers which tasks rang, also from an earlier run. */
    private var lastId = System.currentTimeMillis()

    @Before fun signIn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            phone.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        endSession()
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        tap("Responder")
        see("Active assignments")
    }

    @After fun endSession() {
        // A failed test can leave the list of notifications open, in front of the app.
        ParcelFileDescriptor.AutoCloseInputStream(phone.executeShellCommand("cmd statusbar collapse")).use { it.readBytes() }
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            app.onActivity { runBlocking { it.authTokenManager.clearAuthSession() } }
        }
        notifications.cancelAll()
    }

    @Test fun aTaskRingsOnceAndItsNotificationOpensIt() {
        context.getSystemService(ActivityManager::class.java).appTasks.forEach { it.finishAndRemoveTask() }
        receiveTask(incidentId = 71002)
        val shown = await("a notification") { tasks().singleOrNull() }
        val channel = notifications.getNotificationChannel(shown.notification.channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertNotNull(channel.sound)

        receiveTask(incidentId = 71002, id = lastId)
        // Android 16 soon bundles an app's notifications, and a tap on such a bundle only opens the home page.
        notifications.notify(1, Notification.Builder(context, channel.id).setSmallIcon(shown.notification.smallIcon)
            .setContentTitle("New SOS emergency").build())
        SystemClock.sleep(5_000)
        assertEquals("The same task must not ring again", shown.postTime, tasks().single().postTime)

        tapNotification()
        see("71002")
        assertEquals(emptyList<Any>(), tasksAndSummary())
        phone.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        see("Active assignments")

        phone.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        receiveTask(incidentId = 71001)
        await("the next notification") { tasks().singleOrNull() }
        tapNotification()
        see("71001")
    }

    @Test fun nothingArrivesAfterLoggingOut() {
        receiveTask(incidentId = 71002)
        await("a notification") { tasks().singleOrNull() }
        tap("Profile")
        tap("Log out")
        see("Username")
        assertEquals(emptyList<Any>(), tasksAndSummary())

        receiveTask(incidentId = 71002)
        SystemClock.sleep(2_000)
        assertEquals(emptyList<Any>(), tasksAndSummary())
    }

    private fun receiveTask(incidentId: Long, id: Long = ++lastId) = context.sendBroadcast(
        Intent("com.google.android.c2dm.intent.RECEIVE").setPackage(context.packageName)
            .putExtra("id", "$id")
            .putExtra("user_id", "91002")
            .putExtra("incident_id", "$incidentId")
            .putExtra("type", "DISPATCH_ASSIGNMENT")
            .putExtra("payload", "Your unit TEST RESCUE 1 has been dispatched to incident #$incidentId")
            .putExtra("sent_at", Instant.now().toString())
    )

    private fun tasks() = tasksAndSummary().filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }

    private fun tasksAndSummary() = notifications.activeNotifications.filter { it.tag == AndroidTaskNotifications.TAG }

    private fun tapNotification() {
        phone.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
        tap("New dispatch assignment")
    }

    /** Scrolls down when it is not on the screen. */
    private fun tap(text: String) {
        val label = await("\"$text\"") {
            find { it.text?.toString() == text } ?: null.also {
                find { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
        }
        generateSequence(label) { it.parent }.first { it.isClickable }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun see(text: String) = await("\"$text\"") { find { it.text?.toString() == text } }

    /** The first match on the page in front. */
    private fun find(
        node: AccessibilityNodeInfo? = phone.rootInActiveWindow,
        matches: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? = when {
        node == null -> null
        matches(node) -> node
        else -> (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it), matches) }
    }

    private fun <T : Any> await(what: String, look: () -> T?): T {
        val end = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < end) {
            look()?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("The phone did not show $what in time")
    }
}
