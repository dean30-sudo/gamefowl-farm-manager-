package com.dean.gamefowlmanager.data.local

import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dean.gamefowlmanager.data.local.migration.GfmMigrations
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class GfmDatabaseMigrationInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun farmOwnerAndBirdDataEntryPersistsAfterDatabaseReopen() = runBlocking {
        val name = "gfm_persistence_${UUID.randomUUID()}.db"
        fun openDatabase() = Room.databaseBuilder(context, GfmDatabase::class.java, name)
            .openHelperFactory(ForeignKeyEnforcingOpenHelperFactory())
            .build()

        val firstOpen = openDatabase()
        try {
            firstOpen.coreDao().insertFarm(
                FarmEntity(farmId = "farm-persist", name = "Persist Farm", location = "North", createdAtUtc = "2026-12-05T00:00:00Z")
            )
            firstOpen.coreDao().insertPerson(
                PersonEntity(personId = "owner-persist", fullName = "Farm Owner", createdAtUtc = "2026-12-05T00:00:00Z")
            )
            firstOpen.coreDao().insertFarmPersonLink(
                FarmPersonLinkEntity(farmId = "farm-persist", personId = "owner-persist", role = "FARM_OWNER", isActive = 1, assignedAtUtc = "2026-12-05T00:00:00Z")
            )
            firstOpen.birdDao().insertBird(
                BirdEntity(birdId = "bird-persist", farmId = "farm-persist", wingBand = "WB-001", callName = "First Bird", sex = "MALE", createdAtUtc = "2026-12-05T00:00:00Z")
            )
        } finally {
            firstOpen.close()
        }

        val reopened = openDatabase()
        try {
            assertEquals("Persist Farm", reopened.coreDao().getFarm("farm-persist")?.name)
            assertEquals("FARM_OWNER", reopened.coreDao().getMembership("farm-persist", "owner-persist")?.role)
            assertEquals("First Bird", reopened.birdDao().getBird("farm-persist", "bird-persist")?.callName)
            assertEquals(0, reopened.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun freshRoomDatabaseCreatesV5Scope() {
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
            assertTrue(objects.contains("hatch_chick_events"))
            assertTrue(objects.contains("bird_hatch_source_links"))
            assertTrue(objects.contains("trg_hatch_chick_events_insert_guard"))
            assertTrue(objects.contains("trg_bird_hatch_source_links_insert_guard"))
            assertTrue(objects.contains("trg_hatch_batches_legacy_insert_block"))
            assertTrue(objects.contains("trg_health_subjects_assignment_availability"))
            assertTrue(objects.contains("trg_c07_create_successor_after_approval"))
            assertTrue(objects.contains("trg_c10_v3_reversal_fail_closed"))
            assertTrue(objects.contains("trg_c10_v3_inbound_fail_closed"))
            assertTrue(objects.contains("trg_v3_stock_reversal_cases_security_gate"))
            assertFalse(objects.contains("egg_records"))
            assertFalse(objects.any { it.contains("asset") || it.contains("finance") })
            assertEquals(0, sql.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun freshRoomDatabaseBlocksNewV3StockReversalPostsAtDatabaseLayer() {
        val name = "gfm_reversal_gate_${UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GfmDatabase::class.java, name).build()
        try {
            val sql = database.openHelper.writableDatabase
            val failure = runCatching {
                sql.execSQL("INSERT INTO v3_stock_reversal_cases(reversal_id) VALUES('blocked-case')")
            }.exceptionOrNull()
            assertTrue(
                failure?.message.orEmpty().contains("V3 stock reversal is disabled pending product-owner security approval")
            )
            assertEquals(
                0,
                sql.query("SELECT COUNT(*) FROM v3_stock_reversal_cases WHERE reversal_id='blocked-case'")
                    .use { it.moveToFirst(); it.getInt(0) }
            )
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

    @Test
    fun v4ToV5LinksBirdsToAggregateAssignmentsAndBlocksLegacyWrites() {
        val helper = hatchV4Helper()
        try {
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO hatch_batches(batch_id) VALUES('old-batch')")
            db.execSQL("INSERT INTO chick_cohorts(cohort_id) VALUES('old-cohort')")
            db.beginTransaction()
            try {
                GfmMigrations.MIGRATION_4_5.migrate(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            assertEquals(1, db.query("SELECT batch_id FROM hatch_batches WHERE batch_id='old-batch'").use { it.count })
            assertEquals(1, db.query("SELECT cohort_id FROM chick_cohorts WHERE cohort_id='old-cohort'").use { it.count })
            val healthColumns = db.query("PRAGMA table_info(health_subjects)").use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
            }
            assertTrue(healthColumns.contains("assignment_id"))
            db.execSQL("INSERT INTO farms(farm_id) VALUES('f')")
            db.execSQL("INSERT INTO farm_person_links(farm_id,person_id,is_active) VALUES('f','p',1)")
            db.execSQL("INSERT INTO birds(bird_id,farm_id) VALUES('b','f')")
            db.execSQL("INSERT INTO incubation_cycles(cycle_id,farm_id,status) VALUES('cy','f','COMPLETED')")
            db.execSQL("INSERT INTO incubation_assignments(assignment_id,farm_id,cycle_id) VALUES('a','f','cy')")
            db.execSQL("INSERT INTO hatch_outcomes(outcome_id,farm_id,assignment_id,hatched_count) VALUES('o','f','a',3)")
            db.execSQL("""INSERT INTO bird_hatch_source_links(
                link_id,farm_id,bird_id,assignment_id,idempotency_key,payload_hash,recorded_by_person_id,linked_at_utc
            ) VALUES('l','f','b','a','key-1','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','p','t1')""")
            db.execSQL("""INSERT INTO hatch_chick_events(
                event_id,farm_id,assignment_id,event_type,delta_count,bird_id,idempotency_key,payload_hash,occurred_at_utc,recorded_by_person_id,note
            ) VALUES('e1','f','a','INDIVIDUAL_IDENTIFICATION',-1,'b','key-1','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','t2','p','identified')""")
            val remaining = db.query("""SELECT
                COALESCE((SELECT SUM(hatched_count) FROM hatch_outcomes WHERE farm_id='f' AND assignment_id='a'),0)
                + COALESCE((SELECT SUM(delta_count) FROM hatch_chick_events WHERE farm_id='f' AND assignment_id='a'),0)""").use {
                it.moveToFirst(); it.getLong(0)
            }
            assertEquals(2L, remaining)

            db.execSQL("INSERT INTO birds(bird_id,farm_id) VALUES('b2','f')")
            val duplicateBirdIdentification = runCatching {
                db.execSQL("""INSERT INTO hatch_chick_events(
                    event_id,farm_id,assignment_id,event_type,delta_count,bird_id,idempotency_key,payload_hash,occurred_at_utc,recorded_by_person_id,note
                ) VALUES('e-duplicate','f','a','INDIVIDUAL_IDENTIFICATION',-1,'b','key-duplicate','dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd','t3','p','duplicate identification')""")
            }.exceptionOrNull()
            assertTrue(duplicateBirdIdentification?.message.orEmpty().contains("already has an immutable"))

            val identificationConsumesOne = runCatching {
                db.execSQL("""INSERT INTO hatch_chick_events(
                    event_id,farm_id,assignment_id,event_type,delta_count,bird_id,idempotency_key,payload_hash,occurred_at_utc,recorded_by_person_id,note
                ) VALUES('e-wrong-count','f','a','INDIVIDUAL_IDENTIFICATION',-2,'b2','key-wrong-count','eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee','t3','p','wrong delta')""")
            }.exceptionOrNull()
            assertTrue(identificationConsumesOne?.message.orEmpty().contains("exactly one chick"))

            val shortNote = runCatching {
                db.execSQL("""INSERT INTO hatch_chick_events(
                    event_id,farm_id,assignment_id,event_type,delta_count,bird_id,idempotency_key,payload_hash,occurred_at_utc,recorded_by_person_id,note
                ) VALUES('e-short-note','f','a','MORTALITY',-1,NULL,'key-short-note','ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff','t3','p','x')""")
            }.exceptionOrNull()
            assertTrue(shortNote?.message.orEmpty().contains("3 to 500 characters"))

            val overMortality = runCatching {
                db.execSQL("""INSERT INTO hatch_chick_events(
                    event_id,farm_id,assignment_id,event_type,delta_count,bird_id,idempotency_key,payload_hash,occurred_at_utc,recorded_by_person_id,note
                ) VALUES('e2','f','a','MORTALITY',-3,NULL,'key-2','bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb','t3','p','too many')""")
            }.exceptionOrNull()
            assertTrue(overMortality?.message.orEmpty().contains("exceeds available"))

            db.execSQL("""INSERT INTO hatch_chick_events(
                event_id,farm_id,assignment_id,event_type,delta_count,bird_id,idempotency_key,payload_hash,occurred_at_utc,recorded_by_person_id,note
            ) VALUES('e-valid-mortality','f','a','MORTALITY',-1,NULL,'key-2','bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb','t4','p','observed mortality')""")
            db.execSQL("INSERT INTO birds(bird_id,farm_id) VALUES('b3','f')")
            val reusedEventKey = runCatching {
                db.execSQL("""INSERT INTO bird_hatch_source_links(
                    link_id,farm_id,bird_id,assignment_id,idempotency_key,payload_hash,recorded_by_person_id,linked_at_utc
                ) VALUES('l-reused','f','b3','a','key-2','9999999999999999999999999999999999999999999999999999999999999999','p','t5')""")
            }.exceptionOrNull()
            assertTrue(reusedEventKey?.message.orEmpty().contains("already used by a chick event"))

            db.execSQL("INSERT INTO incubation_cycles(cycle_id,farm_id,status) VALUES('cy-aborted','f','ABORTED')")
            db.execSQL("INSERT INTO incubation_assignments(assignment_id,farm_id,cycle_id) VALUES('a-aborted','f','cy-aborted')")
            db.execSQL("INSERT INTO hatch_outcomes(outcome_id,farm_id,assignment_id,hatched_count) VALUES('o-aborted','f','a-aborted',1)")
            val abortedSource = runCatching {
                db.execSQL("""INSERT INTO bird_hatch_source_links(
                    link_id,farm_id,bird_id,assignment_id,idempotency_key,payload_hash,recorded_by_person_id,linked_at_utc
                ) VALUES('l-aborted','f','b2','a-aborted','key-aborted','cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc','p','t4')""")
            }.exceptionOrNull()
            assertTrue(abortedSource?.message.orEmpty().contains("ABORTED"))

            val immutable = runCatching {
                db.execSQL("UPDATE hatch_chick_events SET note='changed' WHERE event_id='e1'")
            }.exceptionOrNull()
            assertTrue(immutable?.message.orEmpty().contains("append-only"))
            val sourceLinkImmutable = runCatching {
                db.execSQL("DELETE FROM bird_hatch_source_links WHERE link_id='l'")
            }.exceptionOrNull()
            assertTrue(sourceLinkImmutable?.message.orEmpty().contains("append-only"))

            val legacyWrite = runCatching { db.execSQL("INSERT INTO hatch_batches(batch_id) VALUES('legacy-new')") }.exceptionOrNull()
            assertTrue(legacyWrite?.message.orEmpty().contains("read-only"))
            assertEquals(0, db.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            helper.close()
        }
    }

    private fun hatchV4Helper(): SupportSQLiteOpenHelper {
        val name = "gfm_hatch_v4_${UUID.randomUUID()}.db"
        val callback = object : SupportSQLiteOpenHelper.Callback(4) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE farms(farm_id TEXT NOT NULL PRIMARY KEY)")
                db.execSQL("CREATE TABLE farm_person_links(farm_id TEXT NOT NULL,person_id TEXT NOT NULL,is_active INTEGER NOT NULL DEFAULT 1,PRIMARY KEY(farm_id,person_id),FOREIGN KEY(farm_id) REFERENCES farms(farm_id))")
                db.execSQL("CREATE TABLE birds(bird_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,UNIQUE(farm_id,bird_id),FOREIGN KEY(farm_id) REFERENCES farms(farm_id))")
                db.execSQL("CREATE TABLE incubation_cycles(cycle_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,status TEXT NOT NULL,UNIQUE(farm_id,cycle_id),FOREIGN KEY(farm_id) REFERENCES farms(farm_id))")
                db.execSQL("CREATE TABLE incubation_assignments(assignment_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,cycle_id TEXT NOT NULL,UNIQUE(farm_id,assignment_id),FOREIGN KEY(farm_id,cycle_id) REFERENCES incubation_cycles(farm_id,cycle_id))")
                db.execSQL("CREATE TABLE hatch_outcomes(outcome_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,assignment_id TEXT NOT NULL,hatched_count INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE health_subjects(subject_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,subject_type TEXT NOT NULL,bird_id TEXT,cohort_id TEXT,created_at_utc TEXT NOT NULL)")
                db.execSQL("CREATE TABLE hatch_batches(batch_id TEXT NOT NULL PRIMARY KEY)")
                db.execSQL("CREATE TABLE chick_cohorts(cohort_id TEXT NOT NULL PRIMARY KEY)")
                db.execSQL("CREATE TABLE chick_cohort_count_events(event_id TEXT NOT NULL PRIMARY KEY)")
                db.execSQL("CREATE TABLE bird_cohort_memberships(membership_id TEXT NOT NULL PRIMARY KEY)")
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                error("Unexpected helper upgrade $oldVersion -> $newVersion")
            }
        }
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration)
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
