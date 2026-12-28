package com.travelingsalesman.agap.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class Migration17To18Test {
    @Test
    fun migrate17To18_keepsReportsAndRemembersRefusals() {
        val sql = mutableListOf<String>()
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && !args.isNullOrEmpty()) sql += args[0] as String
            null
        } as SupportSQLiteDatabase

        MIGRATION_17_18.migrate(db)

        assertEquals(listOf("ALTER TABLE `local_incident_reports` ADD COLUMN `refusedAtMs` INTEGER"), sql)
        assertEquals(17, MIGRATION_17_18.startVersion)
        assertEquals(18, MIGRATION_17_18.endVersion)
    }
}
