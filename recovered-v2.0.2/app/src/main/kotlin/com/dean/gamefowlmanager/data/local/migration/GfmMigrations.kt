package com.dean.gamefowlmanager.data.local.migration

import android.database.sqlite.SQLiteException
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dean.gamefowlmanager.data.local.V3StockSchemaContract

/**
 * v2 -> v3 hardening migration.
 *
 * Valid approved v2 C-07 cases with a missing reserved successor are backfilled
 * from their immutable request/review fields. Conflicting or incomplete audit
 * data fails closed. New v3 approvals are database-owned.
 *
 * C-10 stock reversals remain fail-closed until independent human verification
 * can be enforced rather than inferred from distinct IDs.
 */

/** Canonical post-hatch ledger guards; legacy hatch tables remain preserved and read-only. */
object HatchSchemaContract {
    fun install(db: SupportSQLiteDatabase) {
        listOf("hatch_batches", "chick_cohorts", "chick_cohort_count_events", "bird_cohort_memberships").forEach { table ->
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_${table}_legacy_insert_block BEFORE INSERT ON ${table} BEGIN SELECT RAISE(ABORT, 'Legacy hatch ledger is read-only; use aggregate assignment outcomes'); END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_${table}_legacy_update_block BEFORE UPDATE ON ${table} BEGIN SELECT RAISE(ABORT, 'Legacy hatch ledger is read-only'); END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_${table}_legacy_delete_block BEFORE DELETE ON ${table} BEGIN SELECT RAISE(ABORT, 'Legacy hatch ledger is preserved and read-only'); END")
        }
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS trg_hatch_chick_events_insert_guard
            BEFORE INSERT ON hatch_chick_events
            BEGIN
                SELECT CASE
                    WHEN NEW.event_type NOT IN ('MORTALITY', 'INDIVIDUAL_IDENTIFICATION') THEN RAISE(ABORT, 'Invalid post-hatch event type')
                    WHEN LENGTH(TRIM(NEW.idempotency_key))=0 THEN RAISE(ABORT, 'Post-hatch event requires an idempotency key')
                    WHEN LENGTH(NEW.payload_hash)!=64 OR NEW.payload_hash GLOB '*[^0-9a-f]*' THEN RAISE(ABORT, 'Post-hatch event requires a SHA-256 payload hash')
                    WHEN NEW.delta_count >= 0 THEN RAISE(ABORT, 'Post-hatch events must reduce available chicks')
                    WHEN LENGTH(TRIM(NEW.note)) < 3 OR LENGTH(NEW.note) > 500 THEN RAISE(ABORT, 'Post-hatch event note must be 3 to 500 characters')
                    WHEN NEW.event_type = 'INDIVIDUAL_IDENTIFICATION' AND NEW.delta_count != -1 THEN RAISE(ABORT, 'Individual identification consumes exactly one chick')
                    WHEN NEW.event_type = 'INDIVIDUAL_IDENTIFICATION' AND EXISTS (
                        SELECT 1 FROM hatch_chick_events prior
                        WHERE prior.farm_id=NEW.farm_id AND prior.bird_id=NEW.bird_id
                          AND prior.event_type='INDIVIDUAL_IDENTIFICATION'
                    ) THEN RAISE(ABORT, 'Bird already has an immutable hatch identification event')
                    WHEN NOT EXISTS (SELECT 1 FROM farm_person_links p WHERE p.farm_id=NEW.farm_id AND p.person_id=NEW.recorded_by_person_id AND p.is_active=1)
                        THEN RAISE(ABORT, 'Post-hatch event requires an active farm member')
                    WHEN EXISTS (
                        SELECT 1 FROM incubation_assignments a
                        JOIN incubation_cycles c ON c.farm_id=a.farm_id AND c.cycle_id=a.cycle_id
                        WHERE a.farm_id=NEW.farm_id AND a.assignment_id=NEW.assignment_id AND c.status='ABORTED'
                    ) THEN RAISE(ABORT, 'Cannot record post-hatch events against an ABORTED cycle')
                    WHEN NEW.event_type = 'MORTALITY' AND NEW.bird_id IS NOT NULL THEN RAISE(ABORT, 'Mortality event cannot identify a bird')
                    WHEN NEW.event_type = 'INDIVIDUAL_IDENTIFICATION' AND NEW.bird_id IS NULL THEN RAISE(ABORT, 'Bird identification event requires a bird')
                    WHEN -NEW.delta_count > (
                        COALESCE((SELECT SUM(ho.hatched_count) FROM hatch_outcomes ho WHERE ho.farm_id=NEW.farm_id AND ho.assignment_id=NEW.assignment_id),0)
                        + COALESCE((SELECT SUM(he.delta_count) FROM hatch_chick_events he WHERE he.farm_id=NEW.farm_id AND he.assignment_id=NEW.assignment_id),0)
                    ) THEN RAISE(ABORT, 'Post-hatch event exceeds available hatched chicks')
                    WHEN NEW.event_type = 'INDIVIDUAL_IDENTIFICATION' AND NOT EXISTS (
                        SELECT 1 FROM bird_hatch_source_links l
                        WHERE l.farm_id=NEW.farm_id AND l.assignment_id=NEW.assignment_id
                          AND l.bird_id=NEW.bird_id AND l.idempotency_key=NEW.idempotency_key
                          AND l.payload_hash=NEW.payload_hash
                    ) THEN RAISE(ABORT, 'Bird identification requires its matching assignment source link')
                END;
            END
        """.trimIndent())
        db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_hatch_chick_events_append_only_update BEFORE UPDATE ON hatch_chick_events BEGIN SELECT RAISE(ABORT, 'hatch_chick_events is append-only'); END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_hatch_chick_events_append_only_delete BEFORE DELETE ON hatch_chick_events BEGIN SELECT RAISE(ABORT, 'hatch_chick_events is append-only'); END")
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS trg_bird_hatch_source_links_insert_guard
            BEFORE INSERT ON bird_hatch_source_links
            BEGIN
                SELECT CASE
                    WHEN LENGTH(TRIM(NEW.idempotency_key))=0 THEN RAISE(ABORT, 'Bird source link requires an idempotency key')
                    WHEN LENGTH(NEW.payload_hash)!=64 OR NEW.payload_hash GLOB '*[^0-9a-f]*' THEN RAISE(ABORT, 'Bird source link requires a SHA-256 payload hash')
                    WHEN EXISTS (SELECT 1 FROM hatch_chick_events prior WHERE prior.farm_id=NEW.farm_id AND prior.idempotency_key=NEW.idempotency_key)
                        THEN RAISE(ABORT, 'Bird source idempotency key was already used by a chick event')
                    WHEN NOT EXISTS (SELECT 1 FROM farm_person_links p WHERE p.farm_id=NEW.farm_id AND p.person_id=NEW.recorded_by_person_id AND p.is_active=1)
                        THEN RAISE(ABORT, 'Bird source link requires an active farm member')
                    WHEN EXISTS (
                        SELECT 1 FROM incubation_assignments a
                        JOIN incubation_cycles c ON c.farm_id=a.farm_id AND c.cycle_id=a.cycle_id
                        WHERE a.farm_id=NEW.farm_id AND a.assignment_id=NEW.assignment_id AND c.status='ABORTED'
                    ) THEN RAISE(ABORT, 'Cannot link a Bird to an ABORTED incubation cycle')
                    WHEN NOT EXISTS (SELECT 1 FROM hatch_outcomes ho WHERE ho.farm_id=NEW.farm_id AND ho.assignment_id=NEW.assignment_id AND ho.hatched_count>0)
                        THEN RAISE(ABORT, 'Bird source link requires a recorded hatched outcome')
                    WHEN (
                        COALESCE((SELECT SUM(ho.hatched_count) FROM hatch_outcomes ho WHERE ho.farm_id=NEW.farm_id AND ho.assignment_id=NEW.assignment_id),0)
                        + COALESCE((SELECT SUM(he.delta_count) FROM hatch_chick_events he WHERE he.farm_id=NEW.farm_id AND he.assignment_id=NEW.assignment_id),0)
                    ) < 1 THEN RAISE(ABORT, 'No unidentified hatched chick remains')
                END;
            END
        """.trimIndent())
        db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_bird_hatch_source_links_append_only_update BEFORE UPDATE ON bird_hatch_source_links BEGIN SELECT RAISE(ABORT, 'bird_hatch_source_links is append-only'); END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_bird_hatch_source_links_append_only_delete BEFORE DELETE ON bird_hatch_source_links BEGIN SELECT RAISE(ABORT, 'bird_hatch_source_links is append-only'); END")
    }
}

object GfmMigrations {
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Reject conflicts before changing any data or trigger definitions.
            val invalidApprovedCases = db.query(
                """
                SELECT COUNT(*)
                FROM bird_correction_cases c
                LEFT JOIN bird_status_events e
                  ON e.event_id = c.reserved_successor_event_id
                WHERE c.case_state = 'APPROVED'
                  AND (
                    c.reviewed_at_utc IS NULL
                    OR TRIM(c.reviewed_at_utc) = ''
                    OR c.reviewed_by_person_id IS NULL
                    OR TRIM(c.reviewed_by_person_id) = ''
                    OR c.reviewed_by_person_id = c.requested_by_person_id
                    OR TRIM(c.reserved_successor_event_id) = ''
                    OR NOT EXISTS (
                        SELECT 1 FROM bird_status_events src
                        WHERE src.event_id = c.source_event_id
                          AND src.farm_id = c.farm_id
                          AND src.bird_id = c.bird_id
                    )
                    OR EXISTS (
                        SELECT 1 FROM bird_status_events other
                        WHERE other.farm_id = c.farm_id
                          AND other.bird_id = c.bird_id
                          AND other.is_correction_successor = 1
                          AND other.supersedes_event_id = c.source_event_id
                          AND other.event_id != c.reserved_successor_event_id
                    )
                    OR (
                        e.event_id IS NOT NULL AND (
                            e.farm_id != c.farm_id
                            OR e.bird_id != c.bird_id
                            OR e.status != c.proposed_status
                            OR COALESCE(e.effective_at_utc, '') != COALESCE(c.reviewed_at_utc, '')
                            OR e.is_correction_successor != 1
                            OR COALESCE(e.supersedes_event_id, '') != c.source_event_id
                            OR COALESCE(e.recorded_by_person_id, '') != COALESCE(c.reviewed_by_person_id, '')
                        )
                    )
                  )
                """.trimIndent()
            ).use { cursor ->
                if (!cursor.moveToFirst()) 0 else cursor.getInt(0)
            }
            if (invalidApprovedCases > 0) {
                throw SQLiteException(
                    "GFM v3 migration blocked: $invalidApprovedCases approved C-07 case(s) contain conflicting or incomplete successor evidence. No rows were changed."
                )
            }

            // Backfill only missing successors from immutable case fields.
            // Existing v2 successor reason strings are retained unchanged.
            db.execSQL(
                """
                INSERT INTO bird_status_events (
                    event_id, farm_id, bird_id, status, effective_at_utc,
                    recorded_by_person_id, reason, is_correction_successor,
                    supersedes_event_id
                )
                SELECT
                    c.reserved_successor_event_id,
                    c.farm_id,
                    c.bird_id,
                    c.proposed_status,
                    c.reviewed_at_utc,
                    c.reviewed_by_person_id,
                    c.reason,
                    1,
                    c.source_event_id
                FROM bird_correction_cases c
                LEFT JOIN bird_status_events e
                  ON e.event_id = c.reserved_successor_event_id
                WHERE c.case_state = 'APPROVED'
                  AND e.event_id IS NULL
                """.trimIndent()
            )

            // Confirm every approved case now has one exact reserved successor.
            val unresolvedApprovedCases = db.query(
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
            if (unresolvedApprovedCases > 0) {
                throw SQLiteException(
                    "GFM v3 migration blocked: $unresolvedApprovedCases approved C-07 case(s) remain without an exact successor after backfill."
                )
            }

            // Room executes migrations transactionally. Replace only named GFM-owned guards.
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

            // Preserve historical C-10 rows but prohibit new reversal writes.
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


            // Additive integer-base-unit ledger. Legacy REAL tables remain intact for history.
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_inventory_items (item_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, name TEXT NOT NULL, category_code TEXT NOT NULL, base_unit_code TEXT NOT NULL, unit_scale INTEGER NOT NULL, is_active INTEGER NOT NULL, FOREIGN KEY(farm_id) REFERENCES farms(farm_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_items_farm_id_item_id ON v3_inventory_items(farm_id, item_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_items_farm_id_name ON v3_inventory_items(farm_id, name)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_inventory_lots (lot_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, item_id TEXT NOT NULL, lot_code TEXT NOT NULL, expiry_date TEXT, quality_state TEXT NOT NULL, FOREIGN KEY(farm_id, item_id) REFERENCES v3_inventory_items(farm_id, item_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_lot_id ON v3_inventory_lots(farm_id, lot_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_item_id ON v3_inventory_lots(farm_id, item_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_item_id_lot_code ON v3_inventory_lots(farm_id, item_id, lot_code)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_stock_movements (movement_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, item_id TEXT NOT NULL, lot_id TEXT, movement_type TEXT NOT NULL, quantity_delta_base_units INTEGER NOT NULL, occurred_at_utc TEXT NOT NULL, recorded_by_person_id TEXT NOT NULL, source_type TEXT NOT NULL, source_id TEXT NOT NULL, idempotency_key TEXT NOT NULL, payload_hash TEXT NOT NULL, FOREIGN KEY(farm_id, item_id) REFERENCES v3_inventory_items(farm_id, item_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, lot_id) REFERENCES v3_inventory_lots(farm_id, lot_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, recorded_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_movement_id ON v3_stock_movements(farm_id, movement_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_idempotency_key ON v3_stock_movements(farm_id, idempotency_key)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_item_id_occurred_at_utc ON v3_stock_movements(farm_id, item_id, occurred_at_utc)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_lot_id ON v3_stock_movements(farm_id, lot_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_recorded_by_person_id ON v3_stock_movements(farm_id, recorded_by_person_id)")
            V3StockSchemaContract.install(db)

            db.query("PRAGMA foreign_key_check").use { cursor ->
                if (cursor.moveToFirst()) {
                    throw SQLiteException("GFM v3 migration blocked: foreign-key validation failed.")
                }
            }
        }
    }

    /**
     * v3 -> v4 adds the evidence-backed integer-ledger C-10 reversal case.
     * Historical v2 REAL reversal tables and rows remain untouched.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS v3_stock_reversal_cases (
                    reversal_id TEXT NOT NULL PRIMARY KEY,
                    farm_id TEXT NOT NULL,
                    original_movement_id TEXT NOT NULL,
                    inbound_movement_id TEXT NOT NULL,
                    movement_payload_hash TEXT NOT NULL,
                    item_id TEXT NOT NULL,
                    lot_id TEXT NOT NULL,
                    reversed_quantity_base_units INTEGER NOT NULL,
                    physical_count_base_units INTEGER NOT NULL,
                    physical_condition TEXT NOT NULL,
                    inspection_method TEXT NOT NULL,
                    inspected_at_utc TEXT NOT NULL,
                    evidence_reference TEXT NOT NULL,
                    evidence_sha256 TEXT NOT NULL,
                    evidence_mime_type TEXT NOT NULL,
                    actor_person_id TEXT NOT NULL,
                    approver_person_id TEXT NOT NULL,
                    verifier_person_id TEXT NOT NULL,
                    reason TEXT NOT NULL,
                    idempotency_key TEXT NOT NULL,
                    created_at_utc TEXT NOT NULL,
                    FOREIGN KEY(farm_id) REFERENCES farms(farm_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, original_movement_id) REFERENCES v3_stock_movements(farm_id, movement_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, lot_id) REFERENCES v3_inventory_lots(farm_id, lot_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, actor_person_id) REFERENCES farm_person_links(farm_id, person_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, approver_person_id) REFERENCES farm_person_links(farm_id, person_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, verifier_person_id) REFERENCES farm_person_links(farm_id, person_id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_reversal_id ON v3_stock_reversal_cases(farm_id, reversal_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_original_movement_id ON v3_stock_reversal_cases(farm_id, original_movement_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_inbound_movement_id ON v3_stock_reversal_cases(farm_id, inbound_movement_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_lot_id ON v3_stock_reversal_cases(farm_id, lot_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_actor_person_id ON v3_stock_reversal_cases(farm_id, actor_person_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_approver_person_id ON v3_stock_reversal_cases(farm_id, approver_person_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_verifier_person_id ON v3_stock_reversal_cases(farm_id, verifier_person_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_reversal_cases_farm_id_idempotency_key ON v3_stock_reversal_cases(farm_id, idempotency_key)")
            V3StockSchemaContract.install(db)
            db.query("PRAGMA foreign_key_check").use {
                if (it.moveToFirst()) throw SQLiteException("GFM v4 migration blocked: C-10 reversal case foreign-key validation failed.")
            }
        }
    }

    /** v4 -> v5: assignment-linked chick events and explicit Bird source links. */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS hatch_chick_events (
                    event_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, assignment_id TEXT NOT NULL,
                    event_type TEXT NOT NULL, delta_count INTEGER NOT NULL, bird_id TEXT,
                    idempotency_key TEXT NOT NULL, payload_hash TEXT NOT NULL,
                    occurred_at_utc TEXT NOT NULL, recorded_by_person_id TEXT NOT NULL, note TEXT NOT NULL,
                    FOREIGN KEY(farm_id, assignment_id) REFERENCES incubation_assignments(farm_id, assignment_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, recorded_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_hatch_chick_events_farm_id_assignment_id_occurred_at_utc ON hatch_chick_events(farm_id, assignment_id, occurred_at_utc)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_hatch_chick_events_farm_id_bird_id ON hatch_chick_events(farm_id, bird_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_hatch_chick_events_farm_id_recorded_by_person_id ON hatch_chick_events(farm_id, recorded_by_person_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_hatch_chick_events_farm_id_idempotency_key ON hatch_chick_events(farm_id, idempotency_key)")
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS bird_hatch_source_links (
                    link_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, bird_id TEXT NOT NULL,
                    assignment_id TEXT NOT NULL, idempotency_key TEXT NOT NULL, payload_hash TEXT NOT NULL,
                    recorded_by_person_id TEXT NOT NULL, linked_at_utc TEXT NOT NULL,
                    FOREIGN KEY(farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, assignment_id) REFERENCES incubation_assignments(farm_id, assignment_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(farm_id, recorded_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bird_hatch_source_links_farm_id_bird_id ON bird_hatch_source_links(farm_id, bird_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bird_hatch_source_links_farm_id_idempotency_key ON bird_hatch_source_links(farm_id, idempotency_key)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_bird_hatch_source_links_farm_id_assignment_id ON bird_hatch_source_links(farm_id, assignment_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_bird_hatch_source_links_farm_id_recorded_by_person_id ON bird_hatch_source_links(farm_id, recorded_by_person_id)")
            db.execSQL("ALTER TABLE health_subjects ADD COLUMN assignment_id TEXT REFERENCES incubation_assignments(assignment_id) ON UPDATE NO ACTION ON DELETE RESTRICT")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_health_subjects_assignment_id ON health_subjects(assignment_id)")
            HatchSchemaContract.install(db)
            db.query("PRAGMA foreign_key_check").use {
                if (it.moveToFirst()) throw SQLiteException("GFM v5 migration blocked: hatch source-link foreign-key validation failed.")
            }
        }
    }


}
