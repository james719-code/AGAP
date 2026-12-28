package com.travelingsalesman.agap.data.repository

import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import com.travelingsalesman.agap.data.remote.dto.AdminAlertDto
import com.travelingsalesman.agap.data.remote.dto.AlertCategory
import com.travelingsalesman.agap.data.remote.dto.AlertSeverity
import kotlinx.coroutines.flow.Flow

interface NotificationRepository {
    fun getUnreadCount(): Flow<Int>
    fun getRecentNotifications(limit: Int): Flow<List<NotificationEntity>>

    /** False when the server couldn't be asked. */
    suspend fun refreshNotifications(): Boolean

    /** Rings for a task that Firebase brought. */
    suspend fun receiveTask(push: Map<String, String>)
    suspend fun markAsRead(id: Long)
    suspend fun markAllAsRead()

    // Admin Alerts
    fun getAdminAlerts(): Flow<List<AdminAlertEntity>>
    fun getUnreadAlertCount(): Flow<Int>

    /** False when the server couldn't be asked. */
    suspend fun refreshAlerts(): Boolean
    suspend fun createAlert(
        title: String,
        body: String,
        category: AlertCategory,
        severity: AlertSeverity,
        isPinned: Boolean = false,
        predefinedMessageId: Long? = null
    ): com.travelingsalesman.agap.core.util.Result<AdminAlertDto>
    suspend fun markAlertAsRead(id: Long)
    suspend fun markAllAlertsAsRead()

    /** Stops a broadcast on every phone that is online. False when the server couldn't be told. */
    suspend fun stopAlert(alert: AdminAlertEntity): Boolean
}
