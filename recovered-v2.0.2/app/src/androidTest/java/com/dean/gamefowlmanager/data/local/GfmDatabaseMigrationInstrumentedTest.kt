package com.dean.gamefowlmanager.data.local

import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GfmDatabaseMigrationInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun freshRoomDatabaseCreatesV3Scope() {
        val name = "gfm_fresh_${UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GfmDatabase::class.java, name).build()
        try {
            val sql = database.openHelper.writableDatabase
            val objects = sql.query(
                "SELECT name FROM sqlite_master WHERE type IN ('table','view','trigger')"
            ).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0).lowercase())
                }
            }
            assertTrue(objects.contains("incubation_assignments"))
            assertTrue(objects.contains("hatch_outcomes"))
            assertTrue(objects.contains("trg_c07_create_successor_after_approval"))
            assertTrue(objects.contains("trg_c10_v3_reversal_fail_closed"))
            assertTrue(objects.contains("trg_c10_v3_inbound_fail_closed"))
            assertFalse(objects.contains("egg_records"))
            assertFalse(objects.any { it.contains("asset") || it.contains("finance") })
            assertEquals(0, sql.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun actualMigrationRejectsLegacyEggRowsAndTransactionPreservesThem() {
        val helper = legacyHelper(eggRows = 1, movements = emptyList())
        try {
            val db = helper.writableDatabase
            val failure = runMigrationExpectingBlock(db)
            assertTrue(failure.message.orEmpty().contains("individual egg records"))
            assertEquals(1, db.query("SELECT COUNT(*) FROM egg_records").use { it.moveToFirst(); it.getInt(0) })
        } finally {
            helper.close()
        }
    }

    @Test
    fun actualMigrationRejectsLegacyFeedingAndTransferRowsAndRollbackRestoresDroppedEmptyEggTable() {
        val legacyTypes = listOf("FEEDING", "TRANSFER_IN", "TRANSFER_OUT")
        val helper = legacyHelper(eggRows = 0, movements = legacyTypes)
        try {
            val db = helper.writableDatabase
            val failure = runMigrationExpectingBlock(db)
            assertTrue(failure.message.orEmpty().contains("feeding/transfer movements"))
            assertEquals(1, db.query("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='egg_records'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(3, db.query("SELECT COUNT(*) FROM inventory_stock_movements").use { it.moveToFirst(); it.getInt(0) })
        } finally {
            helper.close()
        }
    }

    @Test
    fun actualMigrationAcceptsCleanV1AndCreatesAggregateTables() {
        val helper = legacyHelper(eggRows = 0, movements = emptyList())
        try {
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                DatabaseModule.MIGRATION_1_2.migrate(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            assertEquals(0, db.query("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='egg_records'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, db.query("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='incubation_assignments'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, db.query("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='hatch_outcomes'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(0, db.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            helper.close()
        }
    }

    private fun runMigrationExpectingBlock(db: SupportSQLiteDatabase): SQLiteException {
        db.beginTransaction()
        var failure: SQLiteException? = null
        try {
            DatabaseModule.MIGRATION_1_2.migrate(db)
            db.setTransactionSuccessful()
        } catch (error: SQLiteException) {
            failure = error
        } finally {
            db.endTransaction()
        }
        assertNotNull("Expected MIGRATION_1_2 to fail closed", failure)
        return failure!!
    }

    private fun legacyHelper(eggRows: Int, movements: List<String>): SupportSQLiteOpenHelper {
        val name = "gfm_v1_${UUID.randomUUID()}.db"
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE farms(farm_id TEXT NOT NULL PRIMARY KEY)")
                db.execSQL("CREATE TABLE egg_collection_lots(lot_id TEXT NOT NULL, farm_id TEXT NOT NULL, UNIQUE(farm_id,lot_id))")
                db.execSQL("CREATE TABLE incubation_cycles(cycle_id TEXT NOT NULL, farm_id TEXT NOT NULL, UNIQUE(farm_id,cycle_id))")
                db.execSQL("CREATE TABLE egg_records(egg_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, lot_id TEXT NOT NULL)")
                db.execSQL("CREATE TABLE inventory_stock_movements(movement_type TEXT NOT NULL)")
                repeat(eggRows) { index ->
                    db.execSQL("INSERT INTO egg_records(egg_id,farm_id,lot_id) VALUES('egg-$index','farm','lot')")
                }
                movements.forEach { movementType ->
                    db.execSQL("INSERT INTO inventory_stock_movements(movement_type) VALUES(?)", arrayOf(movementType))
                }
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                error("Unexpected helper upgrade $oldVersion -> $newVersion")
            }
        }
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(callback)
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration)
    }
}
