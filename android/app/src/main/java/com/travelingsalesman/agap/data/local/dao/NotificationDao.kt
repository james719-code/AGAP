package com.travelingsalesman.agap.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY createdAt DESC")
    fun getAllNotifications(): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications ORDER BY createdAt DESC LIMIT :limit")
    fun getRecentNotifications(limit: Int): Flow<List<NotificationEntity>>

    @Query("SELECT COUNT(*) FROM notifications WHERE isRead = 0")
    fun getUnreadCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotifications(notifications: List<NotificationEntity>)

    /** Returns -1 when it was saved before. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(notification: NotificationEntity): Long

    @Query("SELECT id FROM notifications")
    suspend fun getIds(): List<Long>

    /** The incidents that this responder got as a task. */
    @Query("SELECT referenceId FROM notifications WHERE type = 'DISPATCH_ASSIGNMENT' AND referenceId IS NOT NULL")
    suspend fun getTaskIncidentIds(): List<String>

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :id")
    suspend fun markAsRead(id: Long)

    @Query("SELECT id FROM notifications WHERE isRead = 1")
    suspend fun getReadIds(): List<Long>

    @Query("UPDATE notifications SET isRead = 1")
    suspend fun markAllAsRead()

    @Query("DELETE FROM notifications")
    suspend fun clearAll()
}
