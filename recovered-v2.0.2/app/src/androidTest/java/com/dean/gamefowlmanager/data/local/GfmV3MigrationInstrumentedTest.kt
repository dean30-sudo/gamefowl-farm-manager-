package com.dean.gamefowlmanager.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dean.gamefowlmanager.data.local.migration.GfmMigrations
import org.junit.Assert.assertEquals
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


    @Test
    fun v2ToV3CreatesScaledIntegerStockLedger() {
        val name = "gfm_v3_stock_${UUID.randomUUID()}.db"
        helper.createDatabase(name, 2).close()
        val migrated = helper.runMigrationsAndValidate(
            name, 3, true, GfmMigrations.MIGRATION_2_3
        )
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

        old.execSQL("""INSERT INTO bird_correction_cases(
            case_id,farm_id,bird_id,source_event_id,proposed_status,reason,
            requested_by_person_id,requested_at_utc,case_state,reserved_successor_event_id
        ) VALUES('new-case','f','b','src','SOLD','original reason','requester','t3','OPEN','new-successor')""")
        old.close()

        val migrated = helper.runMigrationsAndValidate(
            name, 3, true, GfmMigrations.MIGRATION_2_3
        )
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
}
