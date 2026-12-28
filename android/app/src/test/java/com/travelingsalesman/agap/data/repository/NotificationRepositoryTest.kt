package com.travelingsalesman.agap.data.repository

import android.content.ContextWrapper
import com.travelingsalesman.agap.core.bluetooth.meshTokenOf
import com.travelingsalesman.agap.core.bluetooth.toMeshHex
import com.travelingsalesman.agap.core.notification.AdminAlertNotificationCoordinator
import com.travelingsalesman.agap.data.local.dao.AdminAlertDao
import com.travelingsalesman.agap.data.local.dao.NotificationDao
import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import com.travelingsalesman.agap.data.remote.NotificationApiService
import com.travelingsalesman.agap.data.remote.dto.AdminAlertDto
import com.travelingsalesman.agap.data.remote.dto.AlertCategory
import com.travelingsalesman.agap.data.remote.dto.AlertListResponseDto
import com.travelingsalesman.agap.data.remote.dto.AlertSeverity
import com.travelingsalesman.agap.data.remote.dto.MarkReadResponseDto
import com.travelingsalesman.agap.data.remote.dto.NotificationDto
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** What this phone keeps, and what it tells the server, when alerts are refreshed, read and stopped. */
class NotificationRepositoryTest {
    private val notifications = linkedMapOf<Long, NotificationEntity>()
    private val alerts = linkedMapOf<Long, AdminAlertEntity>()
    private val told = mutableListOf<String>()

    private var isOnline = true
    private var listed = listOf(alertDto())
    private var total: Int? = null
    private var stopCode = 200

    @Test
    fun `what was read on this phone stays read, and the server is told`() = runBlocking {
        repository.refreshNotifications()
        repository.refreshAlerts()
        isOnline = false
        repository.markAsRead(5L)
        repository.markAlertAsRead(41L)

        isOnline = true
        assertTrue(repository.refreshNotifications())
        assertTrue(repository.refreshAlerts())

        assertTrue(notifications.getValue(5L).isRead)
        assertFalse("Nobody read this one", notifications.getValue(6L).isRead)
        assertTrue(alerts.getValue(41L).isRead)
        assertEquals(listOf("read 5"), told)
    }

    @Test
    fun `without a server nothing changes, and the caller knows`() = runBlocking {
        repository.refreshAlerts()
        val before = alerts.toMap()

        isOnline = false
        assertFalse(repository.refreshNotifications())
        assertFalse(repository.refreshAlerts())
        assertEquals(before, alerts)
    }

    @Test
    fun `an alert that the server no longer lists has ended`() = runBlocking {
        listed = listOf(alertDto(), alertDto(id = 42L, uuid = "second"))
        repository.refreshAlerts()

        listed = listed.drop(1)
        repository.refreshAlerts()
        assertTrue(alerts.getValue(41L).hasEnded())
        assertFalse(alerts.getValue(42L).hasEnded())

        // Only the first page of a long list came, so a missing alert may still be active.
        listed = emptyList()
        total = 80
        repository.refreshAlerts()
        assertFalse(alerts.getValue(42L).hasEnded())
    }

    @Test
    fun `the alert itself replaces its short notice from Bluetooth`() = runBlocking {
        val notice = alert(id = -7L, uuid = meshTokenOf("first").toMeshHex(), isPlaceholder = true, isRead = true)
        val other = alert(id = -8L, uuid = "0a1b2c3d4e5f", isPlaceholder = true)
        alerts += listOf(notice, other).associateBy { it.id }

        repository.refreshAlerts()

        assertEquals(setOf(-8L, 41L), alerts.keys)
        assertFalse("Its full text is new", alerts.getValue(41L).isRead)
        assertFalse("The server doesn't list alerts that came over Bluetooth", alerts.getValue(-8L).hasEnded())
    }

    @Test
    fun `a broadcast has only ended when the server was told`() = runBlocking {
        repository.refreshAlerts()

        isOnline = false
        assertFalse(repository.stopAlert(alerts.getValue(41L)))
        assertFalse(alerts.getValue(41L).hasEnded())

        isOnline = true
        stopCode = 403
        assertFalse(repository.stopAlert(alerts.getValue(41L)))
        assertFalse(alerts.getValue(41L).hasEnded())

        stopCode = 404 // someone else stopped it already
        assertTrue(repository.stopAlert(alerts.getValue(41L)))
        assertTrue(alerts.getValue(41L).hasEnded())
    }

    @Test
    fun `a broadcast sent offline can be stopped here, one heard over Bluetooth can't`() = runBlocking {
        val sentHere = alert(id = -1L, uuid = "7d0c8a52-0f4e-4f0e-9f0b-0a4a7f1f5b11", isPlaceholder = true)
        val heard = alert(id = -2L, uuid = "0a1b2c3d4e5f", isPlaceholder = true)
        alerts += listOf(sentHere, heard).associateBy { it.id }

        assertTrue(repository.stopAlert(sentHere))
        assertFalse(repository.stopAlert(heard))

        assertTrue(alerts.getValue(-1L).hasEnded())
        assertFalse(alerts.getValue(-2L).hasEnded())
        assertEquals("The server doesn't know either ID", emptyList<String>(), told)
    }

    @Test
    fun `an alert ends when it is stopped or its time is over`() {
        val now = 1_000L
        assertFalse(alert().hasEnded(now))
        assertFalse(alert(expiresAt = now + 1).hasEnded(now))
        assertTrue(alert(expiresAt = now).hasEnded(now))
        assertTrue(alert(isActive = false).hasEnded(now))
    }

    private fun alertDto(id: Long = 41L, uuid: String = "first") = AdminAlertDto(
        id = id, uuid = uuid, authorId = 3L, title = "Flood", body = "Move to higher ground.",
        category = AlertCategory.WEATHER, severity = AlertSeverity.CRITICAL,
        publishedAt = "2026-12-28T08:00:00.000Z", createdAt = "2026-12-28T08:00:00.000Z"
    )

    private fun alert(
        id: Long = 1L,
        uuid: String = "any",
        isActive: Boolean = true,
        expiresAt: Long? = null,
        isPlaceholder: Boolean = false,
        isRead: Boolean = false
    ) = AdminAlertEntity(
        id = id, uuid = uuid, authorId = 0L, authorName = null, title = "Flood", body = "", category = "GENERAL",
        severity = "INFO", isPinned = false, isActive = isActive, publishedAt = 0L, expiresAt = expiresAt,
        createdAt = 0L, isRead = isRead, isPlaceholder = isPlaceholder
    )

    private val api = fake<NotificationApiService> { name, args ->
        if (!isOnline) throw IOException("offline")
        when (name) {
            "listNotifications" -> Response.success(listOf(5L, 6L).map { NotificationDto(id = it, userId = 9L) })
            "markAsRead" -> Response.success(MarkReadResponseDto()).also { told += "read ${args[0]}" }
            "listAlerts" -> Response.success(AlertListResponseDto(listed, total ?: listed.size, limit = 50, offset = 0))
            "deleteAlert" -> if (stopCode == 200) Response.success(Unit) else Response.error<Unit>(stopCode, "".toResponseBody())
            else -> error("Unexpected NotificationApiService.$name")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private val repository = NotificationRepositoryImpl(
        notificationDao = fake<NotificationDao> { name, args ->
            when (name) {
                "getReadIds" -> notifications.values.filter { it.isRead }.map { it.id }
                "insertNotifications" -> Unit.also { notifications += (args[0] as List<NotificationEntity>).associateBy { it.id } }
                "markAsRead" -> Unit.also { notifications.computeIfPresent(args[0] as Long) { _, it -> it.copy(isRead = true) } }
                else -> error("Unexpected NotificationDao.$name")
            }
        },
        adminAlertDao = fake<AdminAlertDao> { name, args ->
            when (name) {
                "getActiveServerAlertIds" -> alerts.values.filter { it.isActive && !it.isPlaceholder }.map { it.id }
                "getAlertById" -> alerts[args[0]]
                "getAlertByUuid" -> alerts.values.find { it.uuid == args[0] }
                "insertAlerts" -> Unit.also { alerts += (args[0] as List<AdminAlertEntity>).associateBy { it.id } }
                "deleteById" -> Unit.also { alerts.remove(args[0]) }
                "markAsRead" -> Unit.also { alerts.computeIfPresent(args[0] as Long) { _, it -> it.copy(isRead = true) } }
                "markEnded" -> Unit.also {
                    (args[0] as List<Long>).forEach { id -> alerts.computeIfPresent(id) { _, it -> it.copy(isActive = false) } }
                }
                else -> error("Unexpected AdminAlertDao.$name")
            }
        },
        apiService = api,
        adminAlertNotifications = AdminAlertNotificationCoordinator(ContextWrapper(null))
    )

    /** Suspend functions work here because each fake answers without suspending. */
    private inline fun <reified T> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, args ?: emptyArray())
        } as T
}
