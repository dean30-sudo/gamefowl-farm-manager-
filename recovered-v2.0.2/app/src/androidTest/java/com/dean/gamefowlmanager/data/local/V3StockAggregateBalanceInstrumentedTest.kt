package com.dean.gamefowlmanager.data.local

import androidx.room.migration.Migration
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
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
class V3StockAggregateBalanceInstrumentedTest {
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
    fun mixedLotAndUnallocatedIssuesCannotOverdrawItemAggregate() {
        val name = "gfm_v3_aggregate_balance_${UUID.randomUUID()}.db"
        val db = helper.createDatabase(name, 2)
        applyMigrations(db, GfmMigrations.MIGRATION_2_3)
        try {
            db.execSQL("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','t0')")
            db.execSQL("INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES('p','Operator','',1,'t0')")
            db.execSQL("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','p','HANDLER',1,'t0')")
            db.execSQL("INSERT INTO v3_inventory_items(item_id,farm_id,name,category_code,base_unit_code,unit_scale,is_active) VALUES('i','f','Feed','FEED','GRAM',1,1)")
            db.execSQL("INSERT INTO v3_inventory_lots(lot_id,farm_id,item_id,lot_code,expiry_date,quality_state) VALUES('l','f','i','LOT-1',NULL,'USABLE')")

            db.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'lot-receipt','f','i','l','GOODS_RECEIPT',1000,'2026-12-01T00:00:00Z','p','TEST','lot-receipt','key-1','hash-1')""")
            db.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'unallocated-receipt','f','i',NULL,'GOODS_RECEIPT',1000,'2026-12-01T00:00:01Z','p','TEST','unallocated-receipt','key-2','hash-2')""")
            db.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'unallocated-issue','f','i',NULL,'STOCK_ISSUE',-1500,'2026-12-01T00:00:02Z','p','TEST','unallocated-issue','key-3','hash-3')""")

            // Lot balance is still 1,000, but aggregate item balance is only 500.
            val overdraw = runCatching {
                db.execSQL("""INSERT INTO v3_stock_movements VALUES(
                    'lot-issue-overdraw','f','i','l','STOCK_ISSUE',-1000,'2026-12-01T00:00:03Z','p','TEST','lot-issue-overdraw','key-4','hash-4')""")
            }.exceptionOrNull()
            assertTrue(
                "Expected item-wide balance guard to reject the mixed-lot overdraw, got: ${overdraw?.message}",
                overdraw?.message.orEmpty().contains("Stock item balance cannot become negative")
            )

            assertEquals(500L, db.query(
                "SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id='f' AND item_id='i'"
            ).use { it.moveToFirst(); it.getLong(0) })
            assertEquals(1000L, db.query(
                "SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id='f' AND lot_id='l'"
            ).use { it.moveToFirst(); it.getLong(0) })

            // A lot issue within both the aggregate and lot balances remains valid.
            db.execSQL("""INSERT INTO v3_stock_movements VALUES(
                'lot-issue-valid','f','i','l','STOCK_ISSUE',-500,'2026-12-01T00:00:04Z','p','TEST','lot-issue-valid','key-5','hash-5')""")
            assertEquals(0L, db.query(
                "SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id='f' AND item_id='i'"
            ).use { it.moveToFirst(); it.getLong(0) })
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
