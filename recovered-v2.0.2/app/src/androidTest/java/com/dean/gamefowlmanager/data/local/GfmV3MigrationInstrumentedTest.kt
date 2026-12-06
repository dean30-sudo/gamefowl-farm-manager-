package com.dean.gamefowlmanager.data.local

import androidx.room.migration.Migration
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dean.gamefowlmanager.data.local.migration.GfmMigrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GfmV3MigrationInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val helper = MigrationTestHelper(
        instrumentation,
        GfmDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    private fun applyMigrations(db: SupportSQLiteDatabase, vararg migrations: Migration) {
        db.beginTransaction()
        try {
            migrations.forEach { it.migrate(db) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Test
    fun populatedV2DatabaseMigratesThroughV5WithoutLosingFarmRecords() {
        val name = "gfm_v2_to_v5_${UUID.randomUUID()}.db"
        val old = helper.createDatabase(name, 2)
        old.execSQL("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','Region','t0')")
        old.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('p','Owner','',1,'t0')")
        old.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','p','FARM_OWNER',1,'t0')")
        old.execSQL("INSERT INTO birds(bird_id,farm_id,wing_band,call_name,sex,created_at_utc) VALUES('b','f','WB-1','Bird 1','MALE','t0')")
        old.close()

        val migrated = helper.runMigrationsAndValidate(
            name,
            5,
            true,
            GfmMigrations.MIGRATION_2_3,
            GfmMigrations.MIGRATION_3_4,
            GfmMigrations.MIGRATION_4_5
        )
        try {
            assertEquals(1, migrated.query("SELECT COUNT(*) FROM farms WHERE farm_id='f'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, migrated.query("SELECT COUNT(*) FROM persons WHERE person_id='p'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, migrated.query("SELECT COUNT(*) FROM farm_person_links WHERE farm_id='f' AND person_id='p'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, migrated.query("SELECT COUNT(*) FROM birds WHERE farm_id='f' AND bird_id='b'").use { it.moveToFirst(); it.getInt(0) })
            assertTrue(migrated.query("SELECT name FROM sqlite_master WHERE type='table' AND name='hatch_chick_events'").use { it.moveToFirst() })
            assertEquals(0, migrated.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun v2ToV3CreatesScaledIntegerStockLedger() {
        val name = "gfm_v3_stock_${UUID.randomUUID()}.db"
        val migrated = helper.createDatabase(name, 2)
        applyMigrations(migrated, GfmMigrations.MIGRATION_2_3)
        try {
            val columns = mutableMapOf<String, String>()
            migrated.query("PRAGMA table_info(v3_stock_movements)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                val typeIndex = cursor.getColumnIndexOrThrow("type")
                while (cursor.moveToNext()) columns[cursor.getString(nameIndex)] = cursor.getString(typeIndex)
            }
            assertEquals("INTEGER", columns["quantity_delta_base_units"])
            assertTrue(columns.containsKey("payload_hash"))
            assertEquals(0, migrated.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun v3StockLedgerEnforcesIntegerBalanceAppendOnlyAndC10FailClosed() {
        val name = "gfm_v3_stock_guards_${UUID.randomUUID()}.db"
        val migrated = helper.createDatabase(name, 2)
        applyMigrations(migrated, GfmMigrations.MIGRATION_2_3)
        try {
            migrated.execSQL("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','t0')")
            migrated.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('p','Operator','',1,'t0')")
            migrated.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','p','HANDLER',1,'t0')")
            migrated.execSQL("INSERT INTO v3_inventory_items(item_id,farm_id,name,category_code,base_unit_code,unit_scale,is_active) VALUES('i','f','Feed','FEED','GRAM',1000,1)")
            migrated.execSQL("INSERT INTO v3_inventory_lots(lot_id,farm_id,item_id,lot_code,expiry_date,quality_state) VALUES('l','f','i','LOT-1','2027-12-31','USABLE')")
            migrated.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'm1','f','i','l','GOODS_RECEIPT',1000,'2026-12-01T00:00:00Z','p','TEST','ref','k1','hash1')""")
            val negative = runCatching {
                migrated.execSQL("""INSERT INTO v3_stock_movements VALUES(
                    'm2','f','i','l','STOCK_ISSUE',-1001,'2026-12-01T00:00:00Z','p','TEST','ref','k2','hash2')""")
            }.exceptionOrNull()
            assertTrue(negative?.message.orEmpty().contains("negative"))
            migrated.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'm3','f','i','l','STOCK_ISSUE',-1000,'2026-12-01T00:00:00Z','p','TEST','ref','k3','hash3')""")
            val immutable = runCatching {
                migrated.execSQL("UPDATE v3_stock_movements SET quantity_delta_base_units=1 WHERE movement_id='m1'")
            }.exceptionOrNull()
            assertTrue(immutable?.message.orEmpty().contains("append-only"))
            val c10 = runCatching {
                migrated.execSQL("""INSERT INTO v3_stock_movements VALUES(
                    'm4','f','i','l','REVERSAL_INBOUND',1,'2026-12-01T00:00:00Z','p','TEST','ref','k4','hash4')""")
            }.exceptionOrNull()
            assertTrue(c10?.message.orEmpty().contains("C-10 disabled"))
            assertEquals(0, migrated.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun v2ToV3CreatesOneDatabaseOwnedSuccessorAndFailsClosedForC10() {
        val name = "gfm_v3_migration_${UUID.randomUUID()}.db"
        val old = helper.createDatabase(name, 2)
        old.execSQL("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','t0')")
        old.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('requester','Requester','',1,'t0')")
        old.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('owner','Owner','',1,'t0')")
        old.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','requester','HANDLER',1,'t0')")
        old.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','owner','FARM_OWNER',1,'t0')")
        old.execSQL("INSERT INTO birds(bird_id,farm_id,wing_band,call_name,sex,created_at_utc) VALUES('b','f','WB1','Bird','MALE','t0')")
        old.execSQL("""INSERT INTO bird_status_events(
            event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason,
            is_correction_successor,supersedes_event_id
        ) VALUES('src','f','b','ACTIVE','t0','requester','initial',0,NULL)""")

        // Existing v2 approval is accepted only when its historical successor is exact.
        old.execSQL("""INSERT INTO bird_correction_cases(
            case_id,farm_id,bird_id,source_event_id,proposed_status,reason,
            requested_by_person_id,requested_at_utc,case_state,reviewed_by_person_id,
            reviewed_at_utc,review_note,reserved_successor_event_id
        ) VALUES('old-case','f','b','src','DECEASED','old request','requester',
            't1','APPROVED','owner','t2','old note','old-successor')""")
        old.execSQL("""INSERT INTO bird_status_events(
            event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason,
            is_correction_successor,supersedes_event_id
        ) VALUES('old-successor','f','b','DECEASED','t2','owner',
            'Approved correction case old-case: old note',1,'src')""")

        // A valid approved v2 case without a reserved successor must be backfilled.
        old.execSQL("INSERT INTO birds(bird_id,farm_id,wing_band,call_name,sex,created_at_utc) VALUES('b2','f','WB2','Bird 2','FEMALE','t0')")
        old.execSQL("""INSERT INTO bird_status_events(
            event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason,
            is_correction_successor,supersedes_event_id
        ) VALUES('src2','f','b2','ACTIVE','t0','requester','initial 2',0,NULL)""")
        old.execSQL("""INSERT INTO bird_correction_cases(
            case_id,farm_id,bird_id,source_event_id,proposed_status,reason,
            requested_by_person_id,requested_at_utc,case_state,reviewed_by_person_id,
            reviewed_at_utc,review_note,reserved_successor_event_id
        ) VALUES('backfill-case','f','b2','src2','SOLD','original backfill reason',
            'requester','t1','APPROVED','owner','t2','legacy note','backfill-successor')""")

        old.execSQL("INSERT INTO birds(bird_id,farm_id,wing_band,call_name,sex,created_at_utc) VALUES('b3','f','WB3','Bird 3','MALE','t0')")
        old.execSQL("""INSERT INTO bird_status_events(
            event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason,
            is_correction_successor,supersedes_event_id
        ) VALUES('src3','f','b3','ACTIVE','t0','requester','initial 3',0,NULL)""")
        old.execSQL("""INSERT INTO bird_correction_cases(
            case_id,farm_id,bird_id,source_event_id,proposed_status,reason,
            requested_by_person_id,requested_at_utc,case_state,reserved_successor_event_id
        ) VALUES('rollback-case','f','b3','src3','SOLD','rollback reason',
            'requester','t3','OPEN','reserved-conflict')""")

        old.execSQL("""INSERT INTO bird_correction_cases(
            case_id,farm_id,bird_id,source_event_id,proposed_status,reason,
            requested_by_person_id,requested_at_utc,case_state,reserved_successor_event_id
        ) VALUES('new-case','f','b','src','SOLD','original reason','requester','t3','OPEN','new-successor')""")
        val migrated = old
        applyMigrations(migrated, GfmMigrations.MIGRATION_2_3)
        try {
            migrated.execSQL("""UPDATE bird_correction_cases SET case_state='APPROVED',
                reviewed_by_person_id='owner', reviewed_at_utc='t4', review_note='separate review note'
                WHERE case_id='new-case'""")
            val row = migrated.query("""SELECT status,effective_at_utc,recorded_by_person_id,
                reason,is_correction_successor,supersedes_event_id
                FROM bird_status_events WHERE event_id='new-successor'""").use { cursor ->
                assertTrue(cursor.moveToFirst())
                listOf(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), cursor.getInt(4).toString(), cursor.getString(5))
            }
            assertEquals(listOf("SOLD","t4","owner","original reason","1","src"), row)
            assertEquals(1, migrated.query(
                "SELECT COUNT(*) FROM bird_status_events WHERE event_id='new-successor'"
            ).use { it.moveToFirst(); it.getInt(0) })
            assertEquals(0, migrated.query("PRAGMA foreign_key_check").use { it.count })

            val backfilled = migrated.query("""SELECT status,effective_at_utc,recorded_by_person_id,
                reason,is_correction_successor,supersedes_event_id
                FROM bird_status_events WHERE event_id='backfill-successor'""").use { cursor ->
                assertTrue(cursor.moveToFirst())
                listOf(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), cursor.getInt(4).toString(), cursor.getString(5))
            }
            assertEquals(listOf("SOLD","t2","owner","original backfill reason","1","src2"), backfilled)
            assertEquals(1, migrated.query(
                "SELECT COUNT(*) FROM bird_status_events WHERE event_id='backfill-successor'"
            ).use { it.moveToFirst(); it.getInt(0) })

            migrated.execSQL("""INSERT INTO bird_status_events(
                event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,
                reason,is_correction_successor,supersedes_event_id
            ) VALUES('reserved-conflict','f','b3','ACTIVE','t4','owner','conflict',0,NULL)""")
            val rollbackFailure = runCatching {
                migrated.execSQL("""UPDATE bird_correction_cases SET case_state='APPROVED',
                    reviewed_by_person_id='owner',reviewed_at_utc='t5',review_note='note'
                    WHERE case_id='rollback-case'""")
            }.exceptionOrNull()
            assertNotNull(rollbackFailure)
            assertEquals("OPEN", migrated.query(
                "SELECT case_state FROM bird_correction_cases WHERE case_id='rollback-case'"
            ).use { it.moveToFirst(); it.getString(0) })

            val blocked = runCatching {
                migrated.execSQL("""INSERT INTO stock_reversal_requests(
                    reversal_id,farm_id,original_movement_id,reversed_quantity,actor_person_id,
                    approver_person_id,verifier_person_id,inbound_movement_id,reason,created_at_utc
                ) VALUES('rev','f','missing',1,'requester','owner','third','inbound','reason','t5')""")
            }.exceptionOrNull()
            assertTrue(blocked?.message.orEmpty().contains("C-10 disabled in v3"))
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    /** Exercises the historical v3→v4 migration contract; normal Room opens add the fail-closed posting gate. */
    @Test
    fun v3ToV4MigrationRetainsHistoricalReversalContractAndRejectsOrphans() {
        val name = "gfm_v4_c10_${UUID.randomUUID()}.db"
        val migrated = helper.createDatabase(name, 2)
        applyMigrations(migrated, GfmMigrations.MIGRATION_2_3, GfmMigrations.MIGRATION_3_4)
        try {
            migrated.execSQL("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','t0')")
            migrated.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('actor','Actor','',1,'t0')")
            migrated.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('owner','Owner','',1,'t0')")
            migrated.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('verifier','Verifier','',1,'t0')")
            migrated.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','actor','HANDLER',1,'t0')")
            migrated.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','owner','FARM_OWNER',1,'t0')")
            migrated.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','verifier','HANDLER',1,'t0')")
            migrated.execSQL("INSERT INTO v3_inventory_items(item_id,farm_id,name,category_code,base_unit_code,unit_scale,is_active) VALUES('i','f','Feed','FEED','GRAM',1,1)")
            migrated.execSQL("INSERT INTO v3_inventory_lots(lot_id,farm_id,item_id,lot_code,expiry_date,quality_state) VALUES('l','f','i','LOT-1',NULL,'USABLE')")
            migrated.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'receipt','f','i','l','GOODS_RECEIPT',1000,'2026-12-01T00:00:00Z','actor','TEST','r','r-key','hash-r')""")
            migrated.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'issue','f','i','l','STOCK_ISSUE',-400,'2026-12-01T00:00:00Z','actor','TEST','i','i-key','hash-i')""")

            val orphan = runCatching {
                migrated.execSQL("""INSERT INTO v3_stock_movements VALUES(
                    'orphan','f','i','l','C10_REVERSAL_INBOUND',1,'2026-12-01T00:00:01Z',
                    'actor','C10_REVERSAL','missing','C10:orphan','hash-o')""")
            }.exceptionOrNull()
            assertTrue(orphan?.message.orEmpty().contains("matching evidence-backed"))

            migrated.execSQL("""INSERT INTO attachments VALUES(
                'att-case-invalid','f','STOCK_REVERSAL','case-invalid','content://test/stock-count-invalid',
                'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
                'image/jpeg','2026-12-01T00:00:01Z')""")
            val mixedQuality = runCatching {
                migrated.execSQL("""INSERT INTO v3_stock_reversal_cases VALUES(
                    'case-invalid','f','issue','inbound-invalid','bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb','i','l',400,1000,'DAMAGED','PHYSICAL_COUNT',
                    '2026-12-01T00:00:00Z','content://test/stock-count-invalid',
                    'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','image/jpeg',
                    'actor','owner','verifier','Physical count confirms damaged return cannot be mixed.',
                    'c10-invalid-key','2026-12-01T00:00:01Z')""")
            }.exceptionOrNull()
            assertTrue(mixedQuality?.message.orEmpty().contains("does not match the original lot quality"))

            migrated.execSQL("""INSERT INTO attachments VALUES(
                'att-case-1','f','STOCK_REVERSAL','case-1','content://test/stock-count-1',
                'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
                'image/jpeg','2026-12-01T00:00:01Z')""")
            migrated.execSQL("""INSERT INTO v3_stock_reversal_cases VALUES(
                'case-1','f','issue','inbound-1','bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb','i','l',400,1000,'USABLE','PHYSICAL_COUNT',
                '2026-12-01T00:00:00Z','content://test/stock-count-1',
                'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','image/jpeg',
                'actor','owner','verifier','Physical count confirms issue was not removed.',
                'c10-key','2026-12-01T00:00:01Z')""")

            assertEquals(1000L, migrated.query(
                "SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id='f' AND lot_id='l'"
            ).use { it.moveToFirst(); it.getLong(0) })
            assertEquals(1, migrated.query(
                "SELECT COUNT(*) FROM v3_stock_reversal_cases WHERE reversal_id='case-1'"
            ).use { it.moveToFirst(); it.getInt(0) })
            migrated.query("SELECT source_type,source_id,idempotency_key,payload_hash FROM v3_stock_movements WHERE movement_id='inbound-1'").use {
                assertTrue(it.moveToFirst())
                assertEquals("C10_REVERSAL", it.getString(0))
                assertEquals("case-1", it.getString(1))
                assertEquals("C10:c10-key", it.getString(2))
                assertEquals("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", it.getString(3))
            }

            val evidenceDelete = runCatching {
                migrated.execSQL("DELETE FROM attachments WHERE entity_id='case-1' AND entity_type='STOCK_REVERSAL'")
            }.exceptionOrNull()
            assertTrue(evidenceDelete?.message.orEmpty().contains("C-10 evidence attachments are append-only"))

            val immutable = runCatching {
                migrated.execSQL("DELETE FROM v3_stock_reversal_cases WHERE reversal_id='case-1'")
            }.exceptionOrNull()
            assertTrue(immutable?.message.orEmpty().contains("append-only"))
            assertEquals(0, migrated.query("PRAGMA foreign_key_check").use { it.count })
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }


}
