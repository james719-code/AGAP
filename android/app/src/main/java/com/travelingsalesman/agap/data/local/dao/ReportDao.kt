package com.travelingsalesman.agap.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.travelingsalesman.agap.data.local.entity.LocalIncidentReportEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: LocalIncidentReportEntity)

    @Query("SELECT * FROM local_incident_reports WHERE reportUuid = :uuid")
    suspend fun getReportByUuid(uuid: String): LocalIncidentReportEntity?

    @Query("SELECT * FROM local_incident_reports WHERE transportToken = :token LIMIT 1")
    suspend fun getReportByToken(token: String): LocalIncidentReportEntity?

    /** Never replaces a position the report already has. */
    @Query("""
        UPDATE local_incident_reports
        SET latitude = :latitude, longitude = :longitude,
            gpsAccuracyMeters = :accuracyMeters, locationSource = 'GPS'
        WHERE transportToken = :token AND latitude IS NULL AND locationSource = 'UNKNOWN'
    """)
    suspend fun addMissingPosition(token: String, latitude: Double, longitude: Double, accuracyMeters: Float?)

    @Query("SELECT * FROM local_incident_reports WHERE logicalId = :logicalId LIMIT 1")
    suspend fun getReportByLogicalId(logicalId: String): LocalIncidentReportEntity?

    @Query("SELECT * FROM local_incident_reports ORDER BY observedTimestampMs DESC")
    fun getAllReportsFlow(): Flow<List<LocalIncidentReportEntity>>

    @Query("SELECT * FROM local_incident_reports WHERE syncState IN ('PENDING', 'PENDING_INTERNET', 'QUEUED_OFFLINE', 'BLE_ONLY') ORDER BY observedTimestampMs ASC")
    suspend fun getPendingReports(): List<LocalIncidentReportEntity>

    /** Refused reports come last, because SQLite sorts NULL first. Among them, the one refused longest ago leads. */
    @Query("SELECT * FROM local_incident_reports WHERE syncState IN ('PENDING', 'PENDING_INTERNET', 'QUEUED_OFFLINE', 'BLE_ONLY') ORDER BY refusedAtMs ASC, observedTimestampMs ASC LIMIT 1")
    suspend fun getNextPendingReport(): LocalIncidentReportEntity?

    /** Leaves out refused reports, which can wait. */
    @Query("SELECT EXISTS(SELECT 1 FROM local_incident_reports WHERE syncState IN ('PENDING', 'PENDING_INTERNET', 'QUEUED_OFFLINE', 'BLE_ONLY') AND refusedAtMs IS NULL LIMIT 1)")
    suspend fun hasPendingReports(): Boolean

    /** Leaves out refused reports, so that a new one still starts an upload. */
    @Query("SELECT COUNT(*) FROM local_incident_reports WHERE syncState IN ('PENDING', 'PENDING_INTERNET', 'QUEUED_OFFLINE', 'BLE_ONLY') AND refusedAtMs IS NULL")
    fun observePendingReportCount(): Flow<Int>

    @Query("UPDATE local_incident_reports SET refusedAtMs = :atMs WHERE reportUuid = :uuid")
    suspend fun markRefused(uuid: String, atMs: Long)

    @Query("SELECT * FROM local_incident_reports ORDER BY observedTimestampMs DESC LIMIT :limit")
    fun getRecentLocalSosHistoryFlow(limit: Int = 200): Flow<List<LocalIncidentReportEntity>>

    @Query("""
        DELETE FROM local_incident_reports
        WHERE reportUuid NOT IN (
            SELECT reportUuid FROM local_incident_reports
            ORDER BY observedTimestampMs DESC
            LIMIT :limit
        )
    """)
    suspend fun deleteOldestReportsExceedingLimit(limit: Int = 200): Int
}
