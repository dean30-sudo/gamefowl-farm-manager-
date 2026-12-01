package com.dean.gamefowlmanager.data.local.migration

import android.database.sqlite.SQLiteException
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v2 -> v3 hardening migration.
 *
 * C-07 successor status events are database-owned from v3 onward.
 * C-10 stock reversals are fail-closed until the offline identity model can
 * establish independent human verification rather than merely distinct IDs.
 */
object GfmMigrations {
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Validate already-approved v2 cases before changing anything.
            // v2 repository code was expected to have inserted one successor event.
            val invalidApprovedCases = db.query(
                """
                SELECT COUNT(*)
                FROM bird_correction_cases c
                LEFT JOIN bird_status_events e
                  ON e.event_id = c.reserved_successor_event_id
                WHERE c.case_state = 'APPROVED'
                  AND (
                    e.event_id IS NULL
                    OR e.farm_id != c.farm_id
                    OR e.bird_id != c.bird_id
                    OR e.status != c.proposed_status
                    OR COALESCE(e.effective_at_utc, '') != COALESCE(c.reviewed_at_utc, '')
                    OR e.is_correction_successor != 1
                    OR COALESCE(e.supersedes_event_id, '') != c.source_event_id
                    OR COALESCE(e.recorded_by_person_id, '') != COALESCE(c.reviewed_by_person_id, '')
                  )
                """.trimIndent()
            ).use { cursor ->
                if (!cursor.moveToFirst()) 0 else cursor.getInt(0)
            }
            if (invalidApprovedCases > 0) {
                throw SQLiteException(
                    "GFM v3 migration blocked: $invalidApprovedCases approved C-07 case(s) have missing or mismatched successor events. No repair is inferred; reconcile the audit trail first."
                )
            }

            // Room runs migrations transactionally. Replace only the named guards.
            db.execSQL("DROP TRIGGER IF EXISTS trg_c07_create_successor_after_approval")
            db.execSQL(
                """
                CREATE TRIGGER trg_c07_create_successor_after_approval
                AFTER UPDATE OF case_state ON bird_correction_cases
                WHEN NEW.case_state = 'APPROVED' AND OLD.case_state != 'APPROVED'
                BEGIN
                    INSERT INTO bird_status_events (
                        event_id, farm_id, bird_id, status, effective_at_utc,
                        recorded_by_person_id, reason, is_correction_successor,
                        supersedes_event_id
                    )
                    VALUES (
                        NEW.reserved_successor_event_id,
                        NEW.farm_id,
                        NEW.bird_id,
                        NEW.proposed_status,
                        COALESCE(NEW.reviewed_at_utc, NEW.requested_at_utc),
                        NEW.reviewed_by_person_id,
                        NEW.reason,
                        1,
                        NEW.source_event_id
                    );
                END
                """.trimIndent()
            )

            // Preserve all existing reversal/audit rows but prohibit new reversal writes.
            // This also blocks the paired REVERSAL_INBOUND movement before a request is made.
            db.execSQL("DROP TRIGGER IF EXISTS trg_c10_reversal_validation")
            db.execSQL("DROP TRIGGER IF EXISTS trg_c10_reversal_inbound_disabled")
            db.execSQL("DROP TRIGGER IF EXISTS trg_c10_v3_reversal_fail_closed")
            db.execSQL(
                """
                CREATE TRIGGER trg_c10_v3_reversal_fail_closed
                BEFORE INSERT ON stock_reversal_requests
                BEGIN
                    SELECT RAISE(ABORT,
                        'C-10 disabled in v3: independent human physical verification is not enforceable in offline mode');
                END
                """.trimIndent()
            )
            db.execSQL("DROP TRIGGER IF EXISTS trg_c10_v3_inbound_fail_closed")
            db.execSQL(
                """
                CREATE TRIGGER trg_c10_v3_inbound_fail_closed
                BEFORE INSERT ON inventory_stock_movements
                WHEN NEW.movement_type = 'REVERSAL_INBOUND'
                BEGIN
                    SELECT RAISE(ABORT,
                        'C-10 disabled in v3: reversal inbound movements require an independently verifiable approval workflow');
                END
                """.trimIndent()
            )

            db.query("PRAGMA foreign_key_check").use { cursor ->
                if (cursor.moveToFirst()) {
                    throw SQLiteException("GFM v3 migration blocked: foreign-key validation failed.")
                }
            }
        }
    }
}
