package com.travelingsalesman.agap.data.repository

import com.travelingsalesman.agap.core.bluetooth.meshTokenOf
import com.travelingsalesman.agap.core.bluetooth.toMeshHex
import com.travelingsalesman.agap.core.notification.AdminAlertNotificationCoordinator
import com.travelingsalesman.agap.core.notification.TaskNotifications
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.dao.AdminAlertDao
import com.travelingsalesman.agap.data.local.dao.NotificationDao
import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import com.travelingsalesman.agap.data.remote.NotificationApiService
import com.travelingsalesman.agap.data.remote.ResponderApiService
import com.travelingsalesman.agap.data.remote.dto.AdminAlertDto
import com.travelingsalesman.agap.data.remote.dto.AlertCategory
import com.travelingsalesman.agap.data.remote.dto.AlertSeverity
import com.travelingsalesman.agap.data.remote.dto.CreateAlertRequestDto
import com.travelingsalesman.agap.data.remote.dto.NotificationDto
import com.travelingsalesman.agap.data.remote.dto.notificationFromPush
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import timber.log.Timber

@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val notificationDao: NotificationDao,
    private val adminAlertDao: AdminAlertDao,
    private val apiService: NotificationApiService,
    private val adminAlertNotifications: AdminAlertNotificationCoordinator,
    private val responderApi: ResponderApiService,
    private val authTokenManager: AuthTokenManager,
    private val taskNotifications: TaskNotifications
) : NotificationRepository {

    override fun getUnreadCount(): Flow<Int> = notificationDao.getUnreadCount()

    override fun getRecentNotifications(limit: Int): Flow<List<NotificationEntity>> =
        notificationDao.getRecentNotifications(limit)

    override suspend fun refreshNotifications(): Boolean {
        return try {
            val listed = apiService.listNotifications().body() ?: return false
            val entities = listed.map { it.toNotificationEntity(::parseServerTime) }
            // The first list after signing in has old tasks, and the person is looking at the app.
            val isFirstList = !authTokenManager.hasListedNotifications()
            if (!isFirstList) ringForNewTasks(entities)
            val readHere = notificationDao.getReadIds().toSet()
            notificationDao.insertNotifications(entities.map { it.copy(isRead = it.isRead || it.id in readHere) })
            // These were read while the server couldn't be told. Without this, they'd be unread again.
            entities.filter { !it.isRead && it.id in readHere }.forEach { apiService.markAsRead(it.id) }
            if (isFirstList) authTokenManager.setNotificationsListed()
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun receiveTask(push: Map<String, String>) {
        val task = notificationFromPush(push)?.toNotificationEntity(::parseServerTime) ?: return
        if (task.type == TASK_TYPE) ringOnce(task)
    }

    /** Firebase usually brought these before. This is for a phone that it did not reach. */
    private suspend fun ringForNewTasks(listed: List<NotificationEntity>) {
        val known = notificationDao.getIds().toSet()
        val tasks = listed.filter { it.type == TASK_TYPE && !it.isRead && it.id !in known }
        if (tasks.isEmpty()) return
        // The phone may have been off for hours. A task that is over by now doesn't ring.
        val dispatches = responderApi.getMyDispatches().body()
        val open = dispatches?.filter { it.status.uppercase() !in CLOSED_TASKS }?.map { it.incidentId.toString() }
        tasks.filter { open == null || it.referenceId in open }.forEach { ringOnce(it) }
    }

    /** Firebase and the sync can bring the same task at the same moment. Only the one that saves it rings. */
    private suspend fun ringOnce(task: NotificationEntity) {
        val isForThisPerson = authTokenManager.userId.first() == task.userId
        if (isForThisPerson && notificationDao.insertIfNew(task) != -1L) taskNotifications.ring(task)
    }

    override suspend fun markAsRead(id: Long) {
        notificationDao.markAsRead(id)
        try {
            apiService.markAsRead(id)
        } catch (_: Exception) {
            // The next refresh tells the server.
        }
    }

    override suspend fun markAllAsRead() {
        notificationDao.markAllAsRead()
        refreshNotifications() // also tells the server
    }

    override fun getAdminAlerts(): Flow<List<AdminAlertEntity>> = adminAlertDao.getActiveAlerts()

    override fun getUnreadAlertCount(): Flow<Int> = adminAlertDao.getUnreadCount()

    /** An open page and the background sync can ask at the same moment. In turn, a new alert rings only once. */
    private val alertsRefresh = Mutex()

    override suspend fun refreshAlerts(): Boolean = alertsRefresh.withLock { fetchAlerts() }

    private suspend fun fetchAlerts(): Boolean {
        return try {
            // Asked first, so that an alert created meanwhile doesn't count as ended.
            val activeBefore = adminAlertDao.getActiveServerAlertIds()
            val response = apiService.listAlerts(activeOnly = true)
            val listed = response.body()
            if (listed == null) {
                Timber.w("Failed to refresh alerts: ${response.code()}")
                return false
            }
            Timber.d("Refreshing alerts: found ${listed.alerts.size} alerts")
            val entities = listed.alerts.map { dto ->
                val entity = dto.toEntity(::parseServerTime)
                val known = adminAlertDao.getAlertById(entity.id)
                if (known == null) {
                    Timber.i("New alert detected: ${entity.title}")
                    adminAlertNotifications.showAlert(entity)
                }
                // The server doesn't store who read an alert, so the mark on this phone stays.
                entity.copy(isRead = entity.isRead || known?.isRead == true)
            }
            entities.forEach { removePlaceholderOf(it) }
            adminAlertDao.insertAlerts(entities)

            // An active alert that the server no longer lists was stopped, or its time is over.
            if (listed.total <= entities.size) {
                markEnded(activeBefore - entities.map { it.id }.toSet())
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            Timber.e(e, "Error refreshing alerts")
            false
        }
    }

    /** Bluetooth brings only a short notice of an alert. It goes away as soon as the alert itself is here. */
    private suspend fun removePlaceholderOf(alert: AdminAlertEntity) {
        val placeholder = adminAlertDao.getAlertByUuid(meshTokenOf(alert.uuid).toMeshHex()) ?: return
        adminAlertDao.deleteById(placeholder.id)
        adminAlertNotifications.hideAlert(placeholder.id)
    }

    override suspend fun createAlert(
        title: String,
        body: String,
        category: AlertCategory,
        severity: AlertSeverity,
        isPinned: Boolean,
        predefinedMessageId: Long?
    ): com.travelingsalesman.agap.core.util.Result<AdminAlertDto> {
        Timber.d("Creating alert: $title, category: $category, severity: $severity, pmId: $predefinedMessageId")
        return try {
            val request = CreateAlertRequestDto(
                title = title,
                body = body,
                category = category.name,
                severity = severity.name,
                isPinned = isPinned,
                // Workaround: Stop sending predefinedMessageId until server-side SQL error is fixed.
                // The server crashes looking up the predefined_messages_legacy table.
                predefinedMessageId = null 
            )
            val response = apiService.createAlert(request)
            if (response.isSuccessful && response.body() != null) {
                val dto = response.body()!!
                Timber.i("Alert created on server: ${dto.uuid} (ID: ${dto.id})")
                val entity = dto.toEntity(::parseServerTime)
                adminAlertDao.insertAlerts(listOf(entity))
                Timber.d("Alert saved to local database: ${entity.uuid}")
                com.travelingsalesman.agap.core.util.Result.Success(dto)
            } else {
                val errorBody = response.errorBody()?.string()
                Timber.w("Failed to create alert on server: ${response.code()}, $errorBody")
                com.travelingsalesman.agap.core.util.Result.Error("Failed to create alert: ${response.code()}")
            }
        } catch (e: Exception) {
            Timber.e(e, "Exception creating alert")
            com.travelingsalesman.agap.core.util.Result.Error(e, "Network error: ${e.localizedMessage}")
        }
    }

    override suspend fun markAlertAsRead(id: Long) {
        try {
            // Backend might not have a dedicated markRead for admin_alerts yet if it's mirrored from notification, 
            // but the requirement says "match in our database (admin_alerts, admin_alert_read)".
            // For now we mark it locally.
            adminAlertDao.markAsRead(id)
        } catch (_: Exception) {}
    }

    override suspend fun markAllAlertsAsRead() = adminAlertDao.markAllAsRead()

    override suspend fun stopAlert(alert: AdminAlertEntity): Boolean {
        val stopped = if (alert.isPlaceholder) {
            // Sent from this phone while offline, the server never got it. But one that came over Bluetooth
            // has a token instead of its real ID, and may still be running on the server.
            alert.uuid != meshTokenOf(alert.uuid).toMeshHex()
        } else try {
            val response = apiService.deleteAlert(alert.id)
            response.isSuccessful || response.code() == 404 // someone else stopped it already
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            false
        }
        if (stopped) markEnded(listOf(alert.id))
        return stopped
    }

    private suspend fun markEnded(ids: List<Long>) {
        adminAlertDao.markEnded(ids)
        ids.forEach(adminAlertNotifications::hideAlert)
    }

    private companion object {
        const val TASK_TYPE = "DISPATCH_ASSIGNMENT"
        val CLOSED_TASKS = setOf("COMPLETED", "CANCELLED")
    }

    private fun parseServerTime(time: String): Long {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            sdf.parse(time)?.time ?: System.currentTimeMillis()
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }
}

internal fun NotificationDto.toNotificationEntity(
    parseServerTime: (String) -> Long
): NotificationEntity = NotificationEntity(
    id = id,
    userId = userId,
    title = title,
    message = message,
    type = type,
    isRead = isRead,
    referenceId = referenceId,
    createdAt = parseServerTime(createdAt)
)

internal fun AdminAlertDto.toEntity(
    parseServerTime: (String) -> Long
): AdminAlertEntity = AdminAlertEntity(
    id = id,
    uuid = uuid,
    authorId = authorId,
    authorName = authorName,
    title = title,
    body = body,
    category = category.name,
    severity = severity.name,
    isPinned = isPinned,
    isActive = isActive,
    publishedAt = parseServerTime(publishedAt),
    expiresAt = expiresAt?.let { parseServerTime(it) },
    createdAt = parseServerTime(createdAt),
    isRead = isRead
)
