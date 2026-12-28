package com.travelingsalesman.agap

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.travelingsalesman.agap.core.notification.EmergencyNotificationCoordinator
import com.travelingsalesman.agap.data.local.AgapDatabase
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A responder hears of every SOS. One that their unit is sent to rings as a task, so it must not ring here too. */
class SosNotificationTest {
    private val phone = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val database = Room.inMemoryDatabaseBuilder(context, AgapDatabase::class.java).build()
    private val coordinator = EmergencyNotificationCoordinator(context, database.notificationDao())

    @Before fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            phone.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        notifications.cancelAll()
    }

    @After fun cleanUp() {
        notifications.cancelAll()
        database.close()
    }

    @Test fun onlyAnSosThatIsNotATaskRings() {
        assertEquals(emptyList<String>(), rungAfter("71002") {
            // The task can reach the phone a moment after its SOS.
            runBlocking { database.notificationDao().insertIfNew(task(incidentId = "71002")) }
        })
        assertEquals(listOf("MEDICAL • Online • #71001"), rungAfter("71001"))
    }

    private fun rungAfter(incidentId: String, then: () -> Unit = {}): List<String> {
        coordinator.recordIncidents(listOf(IncidentEntity(incidentId = incidentId, targetId = "", emergencyType = "MEDICAL",
            latitude = 13.1391, longitude = 123.7438, timestamp = 0, status = "RECEIVED")))
        then()
        SystemClock.sleep(4_000)
        return notifications.activeNotifications.map { it.notification.extras }
            .filter { it.getString(Notification.EXTRA_TITLE) == "New SOS emergency" }
            .map { it.getCharSequence(Notification.EXTRA_TEXT).toString() }
    }

    private fun task(incidentId: String) = NotificationEntity(id = 1, userId = 91002, title = "New dispatch assignment", message = "",
        type = "DISPATCH_ASSIGNMENT", isRead = false, referenceId = incidentId, createdAt = 0)
}
