package com.travelingsalesman.agap.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v18 remembers which reports the server refused, so that they no longer hold up the ones behind them. */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `local_incident_reports` ADD COLUMN `refusedAtMs` INTEGER")
    }
}
