package com.travelingsalesman.agap.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v16 added announcements from Command. Without this step an update from v15 erased the local data. */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) = createAdminAlerts(db)
}

internal fun createAdminAlerts(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `admin_alerts` (
            `id` INTEGER NOT NULL,
            `uuid` TEXT NOT NULL,
            `authorId` INTEGER NOT NULL,
            `authorName` TEXT,
            `title` TEXT NOT NULL,
            `body` TEXT NOT NULL,
            `category` TEXT NOT NULL,
            `severity` TEXT NOT NULL,
            `isPinned` INTEGER NOT NULL,
            `isActive` INTEGER NOT NULL,
            `publishedAt` INTEGER NOT NULL,
            `expiresAt` INTEGER,
            `createdAt` INTEGER NOT NULL,
            `isRead` INTEGER NOT NULL,
            `isPlaceholder` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
        )
        """.trimIndent()
    )
    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_admin_alerts_uuid` ON `admin_alerts` (`uuid`)")
    db.execSQL("CREATE INDEX IF NOT EXISTS `index_admin_alerts_publishedAt` ON `admin_alerts` (`publishedAt`)")
    db.execSQL("CREATE INDEX IF NOT EXISTS `index_admin_alerts_severity` ON `admin_alerts` (`severity`)")
}
