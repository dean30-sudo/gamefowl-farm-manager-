package com.dean.gamefowlmanager.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import android.database.sqlite.SQLiteException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import com.dean.gamefowlmanager.data.local.migration.GfmMigrations
import com.dean.gamefowlmanager.data.local.migration.HatchSchemaContract

@Database(
    entities = [
        // 1. Core Foundation
        FarmEntity::class,
        PersonEntity::class,
        FarmPersonLinkEntity::class,
        IdempotencyRecordEntity::class,
        AttachmentEntity::class,
        ActivityLogEntity::class,
        AuditLogEntity::class,
        ReminderEntity::class,
        ReminderDeliveryEntity::class,
        CustomFieldDefinitionEntity::class,
        CustomFieldValueEntity::class,
        // 2. Breeds, Bloodlines & Bird Management (C-07)
        BreedEntity::class,
        BloodlineEntity::class,
        BirdEntity::class,
        BirdBloodlineAssignmentEntity::class,
        BirdStatusEventEntity::class,
        BirdCorrectionCaseEntity::class,
        // 3. Breeding & Pairing (PO-06)
        PairingEntity::class,
        ObservedBreedingEventEntity::class,
        ParentageAssertionEntity::class,
        CoiSnapshotEntity::class,
        // 4. Egg & Hatch Management
        EggCollectionLotEntity::class,
        IncubationAssignmentEntity::class,
        HatchOutcomeEntity::class,
        HatchChickEventEntity::class,
        BirdHatchSourceLinkEntity::class,
        IncubationCycleEntity::class,
        CandlingSessionEntity::class,
        HatchBatchEntity::class,
        ChickCohortEntity::class,
        ChickCohortCountEventEntity::class,
        BirdCohortMembershipEntity::class,
        // 5. Health & Vaccination
        HealthSubjectEntity::class,
        HealthCaseEntity::class,
        HealthObservationEntity::class,
        TreatmentAdministrationEntity::class,
        VaccinationProgramEntity::class,
        VaccinationRecordEntity::class,
        // 6. Inventory & Stock (C-10)
        InventoryCategoryEntity::class,
        InventoryItemEntity::class,
        InventoryLotEntity::class,
        InventoryStockMovementEntity::class,
        StockReversalRequestEntity::class,
        FeedFormulationEntity::class,
        FeedingRecordEntity::class,
        // v3 canonical integer stock ledger (legacy REAL ledger retained for history)
        V3InventoryItemEntity::class,
        V3InventoryLotEntity::class,
        V3StockMovementEntity::class,
        V3StockReversalCaseEntity::class,
    ],
    version = 5,
    exportSchema = true
)
abstract class GfmDatabase : RoomDatabase() {
    abstract fun coreDao(): CoreDao
    abstract fun birdDao(): BirdDao
    abstract fun breedingDao(): BreedingDao
    abstract fun hatchDao(): HatchDao
    abstract fun healthDao(): HealthDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun v3StockDao(): V3StockDao
}

/**
 * Ensures SQLite foreign key constraints are enabled during SQLiteOpenHelper configuration
 * before WAL/pool connection setup, complementing RoomDatabase.Callback.onOpen.
 */
class ForeignKeyEnforcingOpenHelperFactory(
    private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory()
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val wrappedCallback = object : SupportSQLiteOpenHelper.Callback(configuration.callback.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
                configuration.callback.onConfigure(db)
            }

            override fun onCreate(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
                configuration.callback.onCreate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                configuration.callback.onUpgrade(db, oldVersion, newVersion)
            }

            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                configuration.callback.onDowngrade(db, oldVersion, newVersion)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
                configuration.callback.onOpen(db)
            }

            override fun onCorruption(db: SupportSQLiteDatabase) {
                configuration.callback.onCorruption(db)
            }
        }
        val wrappedConfig = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
            .name(configuration.name)
            .callback(wrappedCallback)
            .noBackupDirectory(configuration.useNoBackupDirectory)
            .allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
            .build()
        return delegate.create(wrappedConfig)
    }
}

/**
 * Installs the current Room v3 SQLite trigger, view, and fail-closed safety contract.
 * The v2 SQL asset remains the migration baseline; v3-only guards are mirrored by MIGRATION_2_3.
 */
object GfmSchemaContract {
    fun installTriggersViewsAndGuards(db: SupportSQLiteDatabase) {
        val statements = listOf(
            // Audit logs append-only
            """
            CREATE TRIGGER IF NOT EXISTS trg_audit_logs_append_only_update
            BEFORE UPDATE ON audit_logs
            BEGIN
                SELECT RAISE(ABORT, 'audit_logs is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_audit_logs_append_only_delete
            BEFORE DELETE ON audit_logs
            BEGIN
                SELECT RAISE(ABORT, 'audit_logs is append-only');
            END;
            """.trimIndent(),

            // C-07 Bird status events append-only
            """
            CREATE TRIGGER IF NOT EXISTS trg_bird_status_events_append_only_update
            BEFORE UPDATE ON bird_status_events
            BEGIN
                SELECT RAISE(ABORT, 'bird_status_events is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_bird_status_events_append_only_delete
            BEFORE DELETE ON bird_status_events
            BEGIN
                SELECT RAISE(ABORT, 'bird_status_events is append-only');
            END;
            """.trimIndent(),

            // C-07 Reserved successor event IDs & review guard
            """
            CREATE TRIGGER IF NOT EXISTS trg_c07_case_reserve_unused_event_id
            BEFORE INSERT ON bird_correction_cases
            WHEN EXISTS (SELECT 1 FROM bird_status_events WHERE event_id = NEW.reserved_successor_event_id)
            BEGIN
                SELECT RAISE(ABORT, 'C-07 violation: reserved_successor_event_id already exists');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c07_correction_case_insert_guard
            BEFORE INSERT ON bird_correction_cases
            BEGIN
                SELECT CASE
                    WHEN NEW.case_state NOT IN ('OPEN', 'CONFLICT_ESCALATED') THEN
                        RAISE(ABORT, 'C-07 violation: new correction case must start in OPEN or CONFLICT_ESCALATED')
                    WHEN NOT EXISTS (
                        SELECT 1 FROM farm_person_links fpl
                        WHERE fpl.farm_id = NEW.farm_id
                          AND fpl.person_id = NEW.requested_by_person_id
                          AND fpl.is_active = 1
                    ) THEN
                        RAISE(ABORT, 'C-07 violation: requester must be an active farm member')
                END;
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c07_ordinary_event_cannot_use_reserved_id
            BEFORE INSERT ON bird_status_events
            WHEN NEW.is_correction_successor = 0
              AND EXISTS (SELECT 1 FROM bird_correction_cases WHERE reserved_successor_event_id = NEW.event_id)
            BEGIN
                SELECT RAISE(ABORT, 'C-07 violation: ordinary status event cannot use reserved successor event ID');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c07_successor_event_must_match_approved_case
            BEFORE INSERT ON bird_status_events
            WHEN NEW.is_correction_successor = 1
              AND NOT EXISTS (
                  SELECT 1 FROM bird_correction_cases c
                  WHERE c.reserved_successor_event_id = NEW.event_id
                    AND c.farm_id = NEW.farm_id
                    AND c.bird_id = NEW.bird_id
                    AND c.case_state = 'APPROVED'
              )
            BEGIN
                SELECT RAISE(ABORT, 'C-07 violation: successor event requires matching APPROVED correction case in same farm and bird');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c07_correction_review_guard
            BEFORE UPDATE ON bird_correction_cases
            BEGIN
                SELECT CASE
                    WHEN OLD.case_state IN ('APPROVED', 'REJECTED') THEN
                        RAISE(ABORT, 'C-07 violation: resolved correction cases are immutable')
                    WHEN NEW.case_id != OLD.case_id
                      OR NEW.farm_id != OLD.farm_id
                      OR NEW.bird_id != OLD.bird_id
                      OR NEW.source_event_id != OLD.source_event_id
                      OR NEW.proposed_status != OLD.proposed_status
                      OR NEW.requested_by_person_id != OLD.requested_by_person_id
                      OR NEW.reserved_successor_event_id != OLD.reserved_successor_event_id THEN
                        RAISE(ABORT, 'C-07 violation: correction case request payload is immutable')
                    WHEN NEW.case_state NOT IN ('APPROVED', 'REJECTED') THEN
                        RAISE(ABORT, 'C-07 violation: correction review must transition to APPROVED or REJECTED')
                    WHEN NEW.reviewed_by_person_id IS NULL THEN
                        RAISE(ABORT, 'C-07 violation: review resolution requires reviewed_by_person_id')
                    WHEN NOT EXISTS (
                        SELECT 1 FROM farm_person_links fpl
                        WHERE fpl.farm_id = OLD.farm_id
                          AND fpl.person_id = NEW.reviewed_by_person_id
                          AND fpl.role != 'OBSERVER'
                          AND fpl.is_active = 1
                    ) THEN
                        RAISE(ABORT, 'C-07 violation: reviewer must be an active non-OBSERVER farm member')
                    WHEN NEW.case_state = 'APPROVED' AND NEW.reviewed_by_person_id = OLD.requested_by_person_id THEN
                        RAISE(ABORT, 'C-07 violation: requester cannot self-approve correction case')
                    WHEN NEW.case_state = 'APPROVED' AND OLD.proposed_status = 'DECEASED' AND NOT EXISTS (
                        SELECT 1 FROM farm_person_links fpl
                        WHERE fpl.farm_id = OLD.farm_id
                          AND fpl.person_id = NEW.reviewed_by_person_id
                          AND fpl.role = 'FARM_OWNER'
                          AND fpl.is_active = 1
                    ) THEN
                        RAISE(ABORT, 'C-07 violation: DECEASED transition requires active FARM_OWNER review')
                END;
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c07_create_successor_after_approval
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
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c07_correction_case_no_delete
            BEFORE DELETE ON bird_correction_cases
            BEGIN
                SELECT RAISE(ABORT, 'C-07 violation: bird_correction_cases cannot be deleted');
            END;
            """.trimIndent(),
            """
            CREATE VIEW IF NOT EXISTS v_bird_effective_status AS
            SELECT
                b.farm_id,
                b.bird_id,
                b.wing_band,
                b.call_name,
                COALESCE(
                    (SELECT bse.status
                     FROM bird_status_events bse
                     WHERE bse.farm_id = b.farm_id AND bse.bird_id = b.bird_id
                     ORDER BY bse.effective_at_utc DESC, bse.rowid DESC
                     LIMIT 1),
                    'ACTIVE'
                ) AS effective_status,
                (SELECT COUNT(*)
                 FROM bird_correction_cases bcc
                 WHERE bcc.farm_id = b.farm_id
                   AND bcc.bird_id = b.bird_id
                   AND bcc.case_state IN ('OPEN', 'CONFLICT_ESCALATED')
                ) AS unresolved_case_count
            FROM birds b;
            """.trimIndent(),

            // Bird lineage & PO-06 pairing guards
            """
            CREATE TRIGGER IF NOT EXISTS trg_birds_lineage_guard_insert
            BEFORE INSERT ON birds
            WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
              OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
              OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
            BEGIN
                SELECT RAISE(ABORT, 'Pedigree violation: bird cannot parent itself and Sire/Dam must be distinct');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_birds_lineage_guard_update
            BEFORE UPDATE ON birds
            WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
              OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
              OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
            BEGIN
                SELECT RAISE(ABORT, 'Pedigree violation: bird cannot parent itself and Sire/Dam must be distinct');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_po06_pairings_distinct_parents_insert
            BEFORE INSERT ON pairings
            WHEN NEW.sire_bird_id = NEW.dam_bird_id
            BEGIN
                SELECT RAISE(ABORT, 'PO-06 violation: pairing requires distinct Sire and Dam birds');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_po06_pairings_distinct_parents_update
            BEFORE UPDATE ON pairings
            WHEN NEW.sire_bird_id = NEW.dam_bird_id
            BEGIN
                SELECT RAISE(ABORT, 'PO-06 violation: pairing requires distinct Sire and Dam birds');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_po06_observed_breeding_events_append_only_update
            BEFORE UPDATE ON observed_breeding_events
            BEGIN
                SELECT RAISE(ABORT, 'PO-06 violation: observed_breeding_events is append-only (duplicates must not be merged)');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_po06_observed_breeding_events_append_only_delete
            BEFORE DELETE ON observed_breeding_events
            BEGIN
                SELECT RAISE(ABORT, 'PO-06 violation: observed_breeding_events is append-only (events must not be deleted)');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_po06_parentage_distinct_insert
            BEFORE INSERT ON parentage_assertions
            WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
              OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
              OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
            BEGIN
                SELECT RAISE(ABORT, 'PO-06 violation: parentage assertion cannot self-parent or reuse Sire/Dam');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_po06_parentage_distinct_update
            BEFORE UPDATE ON parentage_assertions
            WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
              OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
              OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
            BEGIN
                SELECT RAISE(ABORT, 'PO-06 violation: parentage assertion cannot self-parent or reuse Sire/Dam');
            END;
            """.trimIndent(),

            // Hatch consistency & append-only cohort count ledger
            """
            CREATE TRIGGER IF NOT EXISTS trg_egg_collection_lots_non_negative
            BEFORE INSERT ON egg_collection_lots
            WHEN NEW.egg_count < 0
            BEGIN
                SELECT RAISE(ABORT, 'Hatch violation: egg_count cannot be negative');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_egg_collection_lots_non_negative_update
            BEFORE UPDATE ON egg_collection_lots
            WHEN NEW.egg_count < 0
            BEGIN
                SELECT RAISE(ABORT, 'Hatch violation: egg_count cannot be negative');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_incubation_cycles_terminal_guard
            BEFORE UPDATE ON incubation_cycles
            WHEN OLD.status IN ('COMPLETED', 'ABORTED') AND NEW.status != OLD.status
            BEGIN
                SELECT RAISE(ABORT, 'Hatch policy guard: COMPLETED and ABORTED incubation cycles cannot change status');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_candling_sessions_non_negative
            BEFORE INSERT ON candling_sessions
            WHEN NEW.fertile_count < 0 OR NEW.infertile_count < 0 OR NEW.early_dead_count < 0
            BEGIN
                SELECT RAISE(ABORT, 'Hatch violation: candling counts cannot be negative');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_candling_sessions_non_negative_update
            BEFORE UPDATE ON candling_sessions
            WHEN NEW.fertile_count < 0 OR NEW.infertile_count < 0 OR NEW.early_dead_count < 0
            BEGIN
                SELECT RAISE(ABORT, 'Hatch violation: candling counts cannot be negative');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_hatch_batches_count_consistency_insert
            BEFORE INSERT ON hatch_batches
            WHEN NEW.eggs_set < 0
              OR NEW.chicks_hatched < 0
              OR NEW.unhatched_count < 0
              OR (NEW.chicks_hatched + NEW.unhatched_count) > NEW.eggs_set
            BEGIN
                SELECT RAISE(ABORT, 'Hatch consistency violation: chicks_hatched + unhatched_count cannot exceed eggs_set');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_hatch_batches_count_consistency_update
            BEFORE UPDATE ON hatch_batches
            WHEN NEW.eggs_set < 0
              OR NEW.chicks_hatched < 0
              OR NEW.unhatched_count < 0
              OR (NEW.chicks_hatched + NEW.unhatched_count) > NEW.eggs_set
            BEGIN
                SELECT RAISE(ABORT, 'Hatch consistency violation: chicks_hatched + unhatched_count cannot exceed eggs_set');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_cohort_count_events_append_only_update
            BEFORE UPDATE ON chick_cohort_count_events
            BEGIN
                SELECT RAISE(ABORT, 'chick_cohort_count_events is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_cohort_count_events_append_only_delete
            BEFORE DELETE ON chick_cohort_count_events
            BEGIN
                SELECT RAISE(ABORT, 'chick_cohort_count_events is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_cohort_count_non_negative
            BEFORE INSERT ON chick_cohort_count_events
            WHEN (
                COALESCE((SELECT SUM(delta_count) FROM chick_cohort_count_events WHERE farm_id = NEW.farm_id AND cohort_id = NEW.cohort_id), 0)
                + NEW.delta_count
            ) < 0
            BEGIN
                SELECT RAISE(ABORT, 'Cohort count cannot become negative');
            END;
            """.trimIndent(),
            """
            CREATE VIEW IF NOT EXISTS v_chick_cohort_current_counts AS
            SELECT
                cc.farm_id,
                cc.cohort_id,
                cc.cohort_label,
                COALESCE(SUM(cce.delta_count), 0) AS current_count
            FROM chick_cohorts cc
            LEFT JOIN chick_cohort_count_events cce
                ON cce.farm_id = cc.farm_id AND cce.cohort_id = cc.cohort_id
            GROUP BY cc.farm_id, cc.cohort_id, cc.cohort_label;
            """.trimIndent(),

            // Health XOR subject & fail-closed reopen guard
            """
            CREATE TRIGGER IF NOT EXISTS trg_health_subjects_xor_insert
            BEFORE INSERT ON health_subjects
            WHEN NOT (
                (NEW.subject_type = 'BIRD' AND NEW.bird_id IS NOT NULL AND NEW.cohort_id IS NULL AND NEW.assignment_id IS NULL) OR
                (NEW.subject_type = 'CHICK_COHORT' AND NEW.cohort_id IS NOT NULL AND NEW.bird_id IS NULL AND NEW.assignment_id IS NULL) OR
                (NEW.subject_type = 'HATCH_ASSIGNMENT' AND NEW.assignment_id IS NOT NULL AND NEW.bird_id IS NULL AND NEW.cohort_id IS NULL)
            )
            BEGIN
                SELECT RAISE(ABORT, 'Health subject XOR violation: choose exactly one Bird, legacy cohort or hatch assignment');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_health_subjects_xor_update
            BEFORE UPDATE ON health_subjects
            WHEN NOT (
                (NEW.subject_type = 'BIRD' AND NEW.bird_id IS NOT NULL AND NEW.cohort_id IS NULL AND NEW.assignment_id IS NULL) OR
                (NEW.subject_type = 'CHICK_COHORT' AND NEW.cohort_id IS NOT NULL AND NEW.bird_id IS NULL AND NEW.assignment_id IS NULL) OR
                (NEW.subject_type = 'HATCH_ASSIGNMENT' AND NEW.assignment_id IS NOT NULL AND NEW.bird_id IS NULL AND NEW.cohort_id IS NULL)
            )
            BEGIN
                SELECT RAISE(ABORT, 'Health subject XOR violation: choose exactly one Bird, legacy cohort or hatch assignment');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_health_case_no_reopen
            BEFORE UPDATE ON health_cases
            WHEN OLD.status IN ('CLOSED', 'VOIDED') AND NEW.status != OLD.status
            BEGIN
                SELECT RAISE(ABORT, 'Health policy guard: CLOSED and VOIDED cases cannot be reopened');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_health_subjects_assignment_availability
            BEFORE INSERT ON health_subjects
            WHEN NEW.subject_type = 'HATCH_ASSIGNMENT' AND NOT EXISTS (
                SELECT 1
                FROM incubation_assignments a
                WHERE a.assignment_id = NEW.assignment_id AND a.farm_id = NEW.farm_id
                  AND COALESCE((SELECT SUM(ho.hatched_count) FROM hatch_outcomes ho
                                WHERE ho.farm_id = NEW.farm_id AND ho.assignment_id = NEW.assignment_id), 0)
                    + COALESCE((SELECT SUM(he.delta_count) FROM hatch_chick_events he
                                WHERE he.farm_id = NEW.farm_id AND he.assignment_id = NEW.assignment_id), 0) > 0
            )
            BEGIN
                SELECT RAISE(ABORT, 'HATCH_ASSIGNMENT health subject requires unidentified hatched chicks');
            END;
            """.trimIndent(),

            // C-10 Stock ledger & 3-person reversal separation
            """
            CREATE TRIGGER IF NOT EXISTS trg_stock_movements_append_only_update
            BEFORE UPDATE ON inventory_stock_movements
            BEGIN
                SELECT RAISE(ABORT, 'inventory_stock_movements is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_stock_movements_append_only_delete
            BEFORE DELETE ON inventory_stock_movements
            BEGIN
                SELECT RAISE(ABORT, 'inventory_stock_movements is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_stock_movements_no_negative_lot_balance
            BEFORE INSERT ON inventory_stock_movements
            WHEN (
                COALESCE((SELECT SUM(quantity_delta) FROM inventory_stock_movements WHERE farm_id = NEW.farm_id AND lot_id = NEW.lot_id), 0.0)
                + NEW.quantity_delta
            ) < -0.000001
            BEGIN
                SELECT RAISE(ABORT, 'Inventory ledger rule: lot balance cannot drop below zero');
            END;
            """.trimIndent(),
            "DROP TRIGGER IF EXISTS trg_c10_reversal_validation",
            "DROP TRIGGER IF EXISTS trg_c10_reversal_inbound_disabled",
            "DROP TRIGGER IF EXISTS trg_c10_v3_reversal_fail_closed",
            "DROP TRIGGER IF EXISTS trg_c10_v3_inbound_fail_closed",
            """
            CREATE TRIGGER IF NOT EXISTS trg_c10_v3_reversal_fail_closed
            BEFORE INSERT ON stock_reversal_requests
            BEGIN
                SELECT RAISE(ABORT, 'C-10 disabled in v3: independent human physical verification is not enforceable in offline mode');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c10_v3_inbound_fail_closed
            BEFORE INSERT ON inventory_stock_movements
            WHEN NEW.movement_type = 'REVERSAL_INBOUND'
            BEGIN
                SELECT RAISE(ABORT, 'C-10 disabled in v3: reversal inbound movements require an independently verifiable approval workflow');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c10_reversal_append_only_update
            BEFORE UPDATE ON stock_reversal_requests
            BEGIN
                SELECT RAISE(ABORT, 'stock_reversal_requests is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_c10_reversal_append_only_delete
            BEFORE DELETE ON stock_reversal_requests
            BEGIN
                SELECT RAISE(ABORT, 'stock_reversal_requests is append-only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_feeding_records_positive_qty
            BEFORE INSERT ON feeding_records
            WHEN NEW.quantity_fed <= 0.0
            BEGIN
                SELECT RAISE(ABORT, 'Inventory violation: feeding quantity_fed must be positive');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_feeding_records_positive_qty_update
            BEFORE UPDATE ON feeding_records
            WHEN NEW.quantity_fed <= 0.0
            BEGIN
                SELECT RAISE(ABORT, 'Inventory violation: feeding quantity_fed must be positive');
            END;
            """.trimIndent(),
            """
            CREATE VIEW IF NOT EXISTS v_inventory_item_balances AS
            SELECT
                i.farm_id,
                i.item_id,
                i.sku,
                i.name,
                i.unit,
                i.reorder_threshold,
                COALESCE(SUM(m.quantity_delta), 0.0) AS on_hand_qty
            FROM inventory_items i
            LEFT JOIN inventory_stock_movements m
                ON m.farm_id = i.farm_id AND m.item_id = i.item_id
            GROUP BY i.farm_id, i.item_id, i.sku, i.name, i.unit, i.reorder_threshold;
            """.trimIndent(),

            """
            CREATE TRIGGER IF NOT EXISTS trg_assignment_capacity_insert
            BEFORE INSERT ON incubation_assignments
            BEGIN
              SELECT CASE WHEN NEW.quantity_set <= 0 THEN RAISE(ABORT, 'quantity_set must be positive') END;
              SELECT CASE WHEN NEW.quantity_set + COALESCE((SELECT SUM(quantity_set) FROM incubation_assignments WHERE farm_id=NEW.farm_id AND source_lot_id=NEW.source_lot_id),0) > COALESCE((SELECT egg_count FROM egg_collection_lots WHERE farm_id=NEW.farm_id AND lot_id=NEW.source_lot_id),-1) THEN RAISE(ABORT, 'assignment quantity exceeds source egg lot') END;
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_hatch_outcome_capacity_insert
            BEFORE INSERT ON hatch_outcomes
            BEGIN
              SELECT CASE WHEN NEW.hatched_count<0 OR NEW.failed_count<0 OR NEW.infertile_count<0 OR NEW.unknown_count<0 THEN RAISE(ABORT, 'hatch outcomes cannot be negative') END;
              SELECT CASE WHEN COALESCE((SELECT SUM(hatched_count+failed_count+infertile_count+unknown_count) FROM hatch_outcomes WHERE farm_id=NEW.farm_id AND assignment_id=NEW.assignment_id),0) + NEW.hatched_count+NEW.failed_count+NEW.infertile_count+NEW.unknown_count > COALESCE((SELECT quantity_set FROM incubation_assignments WHERE farm_id=NEW.farm_id AND assignment_id=NEW.assignment_id),-1) THEN RAISE(ABORT, 'outcomes exceed quantity_set') END;
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_single_active_farm_insert
            BEFORE INSERT ON farms WHEN EXISTS (SELECT 1 FROM farms)
            BEGIN SELECT RAISE(ABORT, 'Only one farm context is supported'); END;
            """.trimIndent()
        )
        statements.forEach { db.execSQL(it) }
    }
}





// Database-level invariants for the v3 integer stock ledger. Called for fresh,
// migrated and reopened databases so the guards cannot disappear after reopen.
object V3StockSchemaContract {
    fun install(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TRIGGER IF EXISTS trg_v3_stock_movement_sign_guard")
        // Replace the old trigger definition on every open so existing installs receive the aggregate guard.
        db.execSQL("DROP TRIGGER IF EXISTS trg_v3_stock_no_negative_balance")
        val statements = listOf(
            """
            CREATE TRIGGER IF NOT EXISTS trg_v3_stock_movements_append_only_update
            BEFORE UPDATE ON v3_stock_movements
            BEGIN SELECT RAISE(ABORT, 'v3_stock_movements is append-only'); END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_v3_stock_movements_append_only_delete
            BEFORE DELETE ON v3_stock_movements
            BEGIN SELECT RAISE(ABORT, 'v3_stock_movements is append-only'); END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_v3_stock_active_item_guard
            BEFORE INSERT ON v3_stock_movements
            WHEN NOT EXISTS (
                SELECT 1 FROM v3_inventory_items i
                WHERE i.farm_id=NEW.farm_id AND i.item_id=NEW.item_id AND i.is_active=1
            )
            BEGIN SELECT RAISE(ABORT, 'Inactive inventory item cannot receive stock movements'); END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_v3_stock_movement_sign_guard
            BEFORE INSERT ON v3_stock_movements
            BEGIN
                SELECT CASE
                    WHEN NEW.quantity_delta_base_units = 0 THEN RAISE(ABORT, 'Stock quantity cannot be zero')
                    WHEN NEW.movement_type IN ('GOODS_RECEIPT','ADJUSTMENT_IN') AND NEW.quantity_delta_base_units < 0
                        THEN RAISE(ABORT, 'Inbound stock movement must be positive')
                    WHEN NEW.movement_type IN ('STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT') AND NEW.quantity_delta_base_units > 0
                        THEN RAISE(ABORT, 'Outbound stock movement must be negative')
                    WHEN NEW.movement_type = 'REVERSAL_INBOUND'
                        THEN RAISE(ABORT, 'C-10 disabled for legacy reversal movement type')
                    WHEN NEW.movement_type = 'C10_REVERSAL_INBOUND' AND (
                        NEW.quantity_delta_base_units < 0 OR NOT EXISTS (
                            SELECT 1 FROM v3_stock_reversal_cases c
                            WHERE c.farm_id=NEW.farm_id
                              AND c.inbound_movement_id=NEW.movement_id
                              AND c.item_id=NEW.item_id
                              AND c.lot_id=NEW.lot_id
                              AND c.reversed_quantity_base_units=NEW.quantity_delta_base_units
                              AND c.actor_person_id=NEW.recorded_by_person_id
                              AND c.movement_payload_hash=NEW.payload_hash
                              AND NEW.source_type='C10_REVERSAL'
                              AND NEW.source_id=c.reversal_id
                              AND NEW.idempotency_key='C10:' || c.idempotency_key
                              AND NEW.occurred_at_utc=c.created_at_utc
                              AND c.original_movement_id != NEW.movement_id
                        )
                    ) THEN RAISE(ABORT, 'C-10 reversal movement requires a matching evidence-backed reversal case')
                    WHEN NEW.movement_type NOT IN ('GOODS_RECEIPT','ADJUSTMENT_IN','STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT','C10_REVERSAL_INBOUND')
                        THEN RAISE(ABORT, 'Unsupported v3 stock movement type')
                END;
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_v3_stock_no_negative_balance
            BEFORE INSERT ON v3_stock_movements
            WHEN NEW.quantity_delta_base_units < 0
            BEGIN
                SELECT CASE
                    WHEN COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements
                                   WHERE farm_id=NEW.farm_id AND item_id=NEW.item_id),0)
                         + NEW.quantity_delta_base_units < 0
                        THEN RAISE(ABORT, 'Stock item balance cannot become negative')
                    WHEN NEW.lot_id IS NOT NULL AND
                      COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements
                                WHERE farm_id=NEW.farm_id AND lot_id=NEW.lot_id),0)
                      + NEW.quantity_delta_base_units < 0
                        THEN RAISE(ABORT, 'Stock lot balance cannot become negative')
                    WHEN NEW.lot_id IS NOT NULL AND EXISTS(
                      SELECT 1 FROM v3_inventory_lots l
                      WHERE l.farm_id=NEW.farm_id AND l.lot_id=NEW.lot_id
                        AND (l.quality_state!='USABLE' OR
                             (l.expiry_date IS NOT NULL AND l.expiry_date < substr(NEW.occurred_at_utc,1,10)))
                    ) THEN RAISE(ABORT, 'Expired or unusable lot cannot be issued')
                END;
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_v3_inventory_item_scale_guard
            BEFORE INSERT ON v3_inventory_items
            WHEN NEW.unit_scale <= 0 OR length(trim(NEW.base_unit_code))=0
            BEGIN SELECT RAISE(ABORT, 'Inventory base unit and positive scale are required'); END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_v3_inventory_lot_quality_guard
            BEFORE INSERT ON v3_inventory_lots
            WHEN NEW.quality_state NOT IN ('USABLE','DAMAGED','QUARANTINED','EXPIRED')
            BEGIN SELECT RAISE(ABORT, 'Unsupported inventory lot quality state'); END;
            """.trimIndent()
        )
        statements.forEach { statement -> db.execSQL(statement) }

        val hasReversalTable = db.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='v3_stock_reversal_cases'"
        ).use { it.moveToFirst() }
        if (hasReversalTable) {
            val c10Statements = listOf(
                """
                CREATE TRIGGER IF NOT EXISTS trg_v3_stock_reversal_cases_security_gate
                BEFORE INSERT ON v3_stock_reversal_cases
                BEGIN
                    SELECT RAISE(ABORT, 'V3 stock reversal is disabled pending product-owner security approval');
                END;
                """.trimIndent(),
                """
                CREATE TRIGGER IF NOT EXISTS trg_v3_stock_reversal_cases_validate
                BEFORE INSERT ON v3_stock_reversal_cases
                BEGIN
                    SELECT CASE
                        WHEN NEW.reversed_quantity_base_units <= 0 OR NEW.physical_count_base_units < 0
                            THEN RAISE(ABORT, 'C-10 quantities must be positive and physical count non-negative')
                        WHEN NEW.actor_person_id = NEW.approver_person_id
                          OR NEW.actor_person_id = NEW.verifier_person_id
                          OR NEW.approver_person_id = NEW.verifier_person_id
                            THEN RAISE(ABORT, 'C-10 requires three distinct active membership IDs')
                        WHEN length(trim(NEW.reason)) < 8 OR length(trim(NEW.evidence_reference)) = 0
                          OR NEW.evidence_reference NOT LIKE 'content://%'
                          OR length(trim(NEW.evidence_mime_type)) = 0
                          OR length(trim(NEW.inspected_at_utc)) = 0 OR julianday(NEW.inspected_at_utc) IS NULL
                          OR length(trim(NEW.inspection_method)) = 0
                          OR NEW.inspection_method NOT IN ('PHYSICAL_COUNT','WEIGH_SCALE','SEALED_PACKAGE_COUNT','OTHER')
                          OR length(trim(NEW.idempotency_key)) = 0 OR length(trim(NEW.inbound_movement_id)) = 0
                          OR length(NEW.evidence_sha256) != 64 OR NEW.evidence_sha256 GLOB '*[^0-9a-fA-F]*'
                          OR length(NEW.movement_payload_hash) != 64 OR NEW.movement_payload_hash GLOB '*[^0-9a-fA-F]*'
                            THEN RAISE(ABORT, 'C-10 physical inspection evidence is incomplete')
                        WHEN NOT EXISTS (
                            SELECT 1 FROM attachments a
                            WHERE a.farm_id=NEW.farm_id AND a.entity_type='STOCK_REVERSAL'
                              AND a.entity_id=NEW.reversal_id AND a.local_uri=NEW.evidence_reference
                              AND lower(a.sha256_hex)=lower(NEW.evidence_sha256)
                              AND a.mime_type=NEW.evidence_mime_type
                        ) THEN RAISE(ABORT, 'C-10 evidence attachment metadata is missing or does not match')
                        WHEN NEW.physical_condition NOT IN ('USABLE','DAMAGED','QUARANTINED','EXPIRED')
                            THEN RAISE(ABORT, 'C-10 physical condition is invalid')
                        WHEN NEW.physical_condition != COALESCE((
                            SELECT CASE
                                WHEN l.expiry_date IS NOT NULL AND l.expiry_date < substr(NEW.inspected_at_utc,1,10)
                                    THEN 'EXPIRED'
                                ELSE l.quality_state
                            END
                            FROM v3_inventory_lots l
                            WHERE l.farm_id=NEW.farm_id AND l.lot_id=NEW.lot_id
                        ), '')
                            THEN RAISE(ABORT, 'C-10 returned stock condition does not match the original lot quality')
                        WHEN NOT EXISTS (
                            SELECT 1 FROM v3_stock_movements m
                            WHERE m.farm_id=NEW.farm_id AND m.movement_id=NEW.original_movement_id
                              AND m.item_id=NEW.item_id AND m.lot_id=NEW.lot_id
                              AND m.quantity_delta_base_units < 0
                              AND m.movement_type IN ('STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT')
                        ) THEN RAISE(ABORT, 'C-10 original movement must be an eligible outbound movement for the same lot')
                        WHEN NEW.reversed_quantity_base_units >
                            ABS((SELECT quantity_delta_base_units FROM v3_stock_movements
                                 WHERE farm_id=NEW.farm_id AND movement_id=NEW.original_movement_id))
                            - COALESCE((SELECT SUM(reversed_quantity_base_units) FROM v3_stock_reversal_cases
                                        WHERE farm_id=NEW.farm_id AND original_movement_id=NEW.original_movement_id),0)
                            THEN RAISE(ABORT, 'C-10 reversal exceeds the unreversed original quantity')
                        WHEN NEW.physical_count_base_units !=
                            COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements
                                      WHERE farm_id=NEW.farm_id AND lot_id=NEW.lot_id),0)
                            + NEW.reversed_quantity_base_units
                            THEN RAISE(ABORT, 'C-10 physical count does not exactly reconcile to the proposed reversal quantity')
                        WHEN NOT EXISTS (SELECT 1 FROM farm_person_links WHERE farm_id=NEW.farm_id AND person_id=NEW.actor_person_id AND is_active=1)
                          OR NOT EXISTS (SELECT 1 FROM farm_person_links WHERE farm_id=NEW.farm_id AND person_id=NEW.verifier_person_id AND is_active=1)
                            THEN RAISE(ABORT, 'C-10 actor and verifier must be active farm members')
                        WHEN NOT EXISTS (SELECT 1 FROM farm_person_links WHERE farm_id=NEW.farm_id AND person_id=NEW.approver_person_id AND is_active=1 AND role IN ('FARM_OWNER','MANAGER'))
                            THEN RAISE(ABORT, 'C-10 approver must be an active FARM_OWNER or MANAGER')
                        WHEN EXISTS (SELECT 1 FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND movement_id=NEW.inbound_movement_id)
                            THEN RAISE(ABORT, 'C-10 inbound movement ID already exists')
                    END;
                END;
                """.trimIndent(),
                """
                CREATE TRIGGER IF NOT EXISTS trg_v3_stock_reversal_cases_create_movement
                AFTER INSERT ON v3_stock_reversal_cases
                BEGIN
                    INSERT INTO v3_stock_movements (
                        movement_id, farm_id, item_id, lot_id, movement_type,
                        quantity_delta_base_units, occurred_at_utc, recorded_by_person_id,
                        source_type, source_id, idempotency_key, payload_hash
                    ) VALUES (
                        NEW.inbound_movement_id, NEW.farm_id, NEW.item_id, NEW.lot_id,
                        'C10_REVERSAL_INBOUND', NEW.reversed_quantity_base_units,
                        NEW.created_at_utc, NEW.actor_person_id, 'C10_REVERSAL',
                        NEW.reversal_id, 'C10:' || NEW.idempotency_key, NEW.movement_payload_hash
                    );
                END;
                """.trimIndent(),
                """
                CREATE TRIGGER IF NOT EXISTS trg_v3_stock_reversal_cases_append_only_update
                BEFORE UPDATE ON v3_stock_reversal_cases
                BEGIN SELECT RAISE(ABORT, 'v3_stock_reversal_cases is append-only'); END;
                """.trimIndent(),
                """
                CREATE TRIGGER IF NOT EXISTS trg_v3_stock_reversal_cases_append_only_delete
                BEFORE DELETE ON v3_stock_reversal_cases
                BEGIN SELECT RAISE(ABORT, 'v3_stock_reversal_cases is append-only'); END;
                """.trimIndent(),
                """
                CREATE TRIGGER IF NOT EXISTS trg_v3_c10_evidence_attachments_append_only_update
                BEFORE UPDATE ON attachments
                WHEN OLD.entity_type='STOCK_REVERSAL'
                BEGIN SELECT RAISE(ABORT, 'C-10 evidence attachments are append-only'); END;
                """.trimIndent(),
                """
                CREATE TRIGGER IF NOT EXISTS trg_v3_c10_evidence_attachments_append_only_delete
                BEFORE DELETE ON attachments
                WHEN OLD.entity_type='STOCK_REVERSAL'
                BEGIN SELECT RAISE(ABORT, 'C-10 evidence attachments are append-only'); END;
                """.trimIndent(),
            )
            c10Statements.forEach { statement -> db.execSQL(statement) }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Never infer aggregate lots from per-egg records. Refuse upgrade with evidence intact.
            val hasEggTable = db.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name='egg_records'").use { it.moveToFirst() }
            if (hasEggTable) {
                val count = db.query("SELECT COUNT(*) FROM egg_records").use { it.moveToFirst(); it.getInt(0) }
                if (count > 0) throw SQLiteException("GFM v2.0.2 migration blocked: legacy individual egg records require manual reconciliation; no data was changed.")
                db.execSQL("DROP TABLE egg_records")
            }
            val invalidMovements = db.query("SELECT COUNT(*) FROM inventory_stock_movements WHERE movement_type IN ('FEEDING','TRANSFER_IN','TRANSFER_OUT')").use { it.moveToFirst(); it.getInt(0) }
            if (invalidMovements > 0) throw SQLiteException("GFM v2.0.2 migration blocked: legacy feeding/transfer movements require manual review; no data was changed.")
            db.execSQL("CREATE TABLE IF NOT EXISTS incubation_assignments (assignment_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, cycle_id TEXT NOT NULL, source_lot_id TEXT NOT NULL, quantity_set INTEGER NOT NULL, assigned_at_utc TEXT NOT NULL, FOREIGN KEY(farm_id) REFERENCES farms(farm_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, source_lot_id) REFERENCES egg_collection_lots(farm_id, lot_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, cycle_id) REFERENCES incubation_cycles(farm_id, cycle_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_incubation_assignments_farm_id_assignment_id ON incubation_assignments(farm_id, assignment_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_incubation_assignments_farm_id_source_lot_id ON incubation_assignments(farm_id, source_lot_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_incubation_assignments_farm_id_cycle_id ON incubation_assignments(farm_id, cycle_id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS hatch_outcomes (outcome_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, assignment_id TEXT NOT NULL, hatched_count INTEGER NOT NULL, failed_count INTEGER NOT NULL, infertile_count INTEGER NOT NULL, unknown_count INTEGER NOT NULL, recorded_at_utc TEXT NOT NULL, note TEXT NOT NULL, FOREIGN KEY(farm_id, assignment_id) REFERENCES incubation_assignments(farm_id, assignment_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_hatch_outcomes_farm_id_assignment_id ON hatch_outcomes(farm_id, assignment_id)")
            // Remove legacy excluded tables only after the migration preconditions pass.
            listOf("asset_status_events", "asset_maintenance_records", "farm_assets", "finance_operational_ledger").forEach { table ->
                db.execSQL("DROP TABLE IF EXISTS \"$table\"")
            }
            db.execSQL("DROP VIEW IF EXISTS v_nonfinancial_farm_summary")
            db.execSQL("DROP VIEW IF EXISTS v_inventory_on_hand")
            db.query("PRAGMA foreign_key_check").use {
                if (it.moveToFirst()) throw SQLiteException("GFM v2.0.2 migration blocked: foreign key validation failed.")
            }
        }
    }

    @Provides
    @Singleton
    fun provideGfmDatabase(@ApplicationContext context: Context): GfmDatabase =
        buildDatabase(context, "gfm_farm_offline.db")

    fun buildDatabase(context: Context, databaseName: String): GfmDatabase {
        return Room.databaseBuilder(context, GfmDatabase::class.java, databaseName)
            .addMigrations(MIGRATION_1_2, GfmMigrations.MIGRATION_2_3, GfmMigrations.MIGRATION_3_4, GfmMigrations.MIGRATION_4_5)
            .openHelperFactory(ForeignKeyEnforcingOpenHelperFactory())
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL("PRAGMA foreign_keys = ON;")
                    GfmSchemaContract.installTriggersViewsAndGuards(db)
                    V3StockSchemaContract.install(db)
                    HatchSchemaContract.install(db)
                }

                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    db.execSQL("PRAGMA foreign_keys = ON;")
                    GfmSchemaContract.installTriggersViewsAndGuards(db)
                    V3StockSchemaContract.install(db)
                    HatchSchemaContract.install(db)
                }
            })
            .build()
    }

    @Provides fun provideCoreDao(db: GfmDatabase): CoreDao = db.coreDao()
    @Provides fun provideBirdDao(db: GfmDatabase): BirdDao = db.birdDao()
    @Provides fun provideBreedingDao(db: GfmDatabase): BreedingDao = db.breedingDao()
    @Provides fun provideHatchDao(db: GfmDatabase): HatchDao = db.hatchDao()
    @Provides fun provideHealthDao(db: GfmDatabase): HealthDao = db.healthDao()
    @Provides fun provideInventoryDao(db: GfmDatabase): InventoryDao = db.inventoryDao()
    @Provides fun provideV3StockDao(db: GfmDatabase): V3StockDao = db.v3StockDao()
}
