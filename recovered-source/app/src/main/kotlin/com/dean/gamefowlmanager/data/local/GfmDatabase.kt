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
import kotlinx.coroutines.flow.Flow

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
        // GFM v3 additive canonical successor tables
        V3LocalActorEntity::class,
        V3ActorRoleGrantEntity::class,
        V3BirdStatusEventEntity::class,
        V3BirdCorrectionCaseEntity::class,
        V3BirdCorrectionReviewEntity::class,
        V3BirdCorrectionResolutionEntity::class,
        V3InventoryItemEntity::class,
        V3InventoryLotEntity::class,
        V3StockMovementEntity::class,
        V3StockReversalEntity::class,
    ],
    version = 3,
    exportSchema = true
)
abstract class GfmDatabase : RoomDatabase() {
    abstract fun coreDao(): CoreDao
    abstract fun birdDao(): BirdDao
    abstract fun breedingDao(): BreedingDao
    abstract fun hatchDao(): HatchDao
    abstract fun healthDao(): HealthDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun canonicalDao(): GfmV3Dao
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
 * Installs the full SQLite trigger, view, and C-11 block contract matching assets/gfm_schema_v1.sql.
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
                (NEW.subject_type = 'BIRD' AND NEW.bird_id IS NOT NULL AND NEW.cohort_id IS NULL) OR
                (NEW.subject_type = 'CHICK_COHORT' AND NEW.cohort_id IS NOT NULL AND NEW.bird_id IS NULL)
            )
            BEGIN
                SELECT RAISE(ABORT, 'Health subject XOR violation: BIRD requires bird_id only; CHICK_COHORT requires cohort_id only');
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS trg_health_subjects_xor_update
            BEFORE UPDATE ON health_subjects
            WHEN NOT (
                (NEW.subject_type = 'BIRD' AND NEW.bird_id IS NOT NULL AND NEW.cohort_id IS NULL) OR
                (NEW.subject_type = 'CHICK_COHORT' AND NEW.cohort_id IS NOT NULL AND NEW.bird_id IS NULL)
            )
            BEGIN
                SELECT RAISE(ABORT, 'Health subject XOR violation: BIRD requires bird_id only; CHICK_COHORT requires cohort_id only');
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
            """
            CREATE TRIGGER IF NOT EXISTS trg_c10_reversal_validation
            BEFORE INSERT ON stock_reversal_requests
            BEGIN
                SELECT CASE
                    WHEN NEW.actor_person_id = NEW.approver_person_id
                      OR NEW.actor_person_id = NEW.verifier_person_id
                      OR NEW.approver_person_id = NEW.verifier_person_id THEN
                        RAISE(ABORT, 'C-10 violation: actor, approver, and verifier must be three distinct people')
                    WHEN NOT EXISTS (
                        SELECT 1 FROM farm_person_links fpl
                        WHERE fpl.farm_id = NEW.farm_id
                          AND fpl.person_id = NEW.actor_person_id
                          AND fpl.is_active = 1
                    ) THEN
                        RAISE(ABORT, 'C-10 violation: actor must be an active farm member')
                    WHEN NOT EXISTS (
                        SELECT 1 FROM farm_person_links fpl
                        WHERE fpl.farm_id = NEW.farm_id
                          AND fpl.person_id = NEW.verifier_person_id
                          AND fpl.is_active = 1
                    ) THEN
                        RAISE(ABORT, 'C-10 violation: verifier must be an active farm member')
                    WHEN NOT EXISTS (
                        SELECT 1 FROM farm_person_links fpl
                        WHERE fpl.farm_id = NEW.farm_id
                          AND fpl.person_id = NEW.approver_person_id
                          AND fpl.role IN ('FARM_OWNER', 'MANAGER')
                          AND fpl.is_active = 1
                    ) THEN
                        RAISE(ABORT, 'C-10 violation: approver must be active FARM_OWNER or MANAGER')
                    WHEN NOT EXISTS (
                        SELECT 1 FROM inventory_stock_movements m
                        WHERE m.farm_id = NEW.farm_id
                          AND m.movement_id = NEW.original_movement_id
                          AND m.movement_type IN ('VACCINATION_USAGE')
                          AND m.quantity_delta < 0.0
                          AND NEW.reversed_quantity > 0.0
                          AND NEW.reversed_quantity <= ABS(m.quantity_delta)
                    ) THEN
                        RAISE(ABORT, 'C-10 violation: reversal requires eligible outbound movement and quantity within original cap')
                    WHEN NOT EXISTS (
                        SELECT 1
                        FROM inventory_stock_movements orig
                        JOIN inventory_stock_movements inb
                          ON inb.farm_id = orig.farm_id
                         AND inb.item_id = orig.item_id
                         AND inb.lot_id = orig.lot_id
                        WHERE orig.farm_id = NEW.farm_id
                          AND orig.movement_id = NEW.original_movement_id
                          AND inb.movement_id = NEW.inbound_movement_id
                          AND inb.movement_type = 'REVERSAL_INBOUND'
                          AND ABS(inb.quantity_delta - NEW.reversed_quantity) < 0.000001
                    ) THEN
                        RAISE(ABORT, 'C-10 violation: paired inbound movement must be REVERSAL_INBOUND matching item, lot, and reversed_quantity')
                END;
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

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Additive migration only: preserve all v2 rows/tables and introduce a
            // separate canonical v3 write model. No REAL stock values are converted
            // implicitly; an explicit, reconciled unit-scale migration is required.
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_local_actors (actor_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, display_name TEXT NOT NULL, is_active INTEGER NOT NULL, created_at_utc TEXT NOT NULL, disabled_at_utc TEXT, FOREIGN KEY(farm_id) REFERENCES farms(farm_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_local_actors_farm_id_actor_id ON v3_local_actors(farm_id, actor_id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_actor_role_grants (grant_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, actor_id TEXT NOT NULL, role_code TEXT NOT NULL, authorization_scope TEXT NOT NULL, granted_by_actor_id TEXT NOT NULL, granted_at_utc TEXT NOT NULL, revoked_at_utc TEXT, FOREIGN KEY(farm_id, actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_actor_role_grants_farm_id_actor_id ON v3_actor_role_grants(farm_id, actor_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_actor_role_grants_farm_id_role_code_revoked_at_utc ON v3_actor_role_grants(farm_id, role_code, revoked_at_utc)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_bird_status_events (event_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, bird_id TEXT NOT NULL, status_code TEXT NOT NULL, effective_at_utc TEXT NOT NULL, recorded_at_utc TEXT NOT NULL, recorded_by_actor_id TEXT NOT NULL, reason TEXT NOT NULL, FOREIGN KEY(farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, recorded_by_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_bird_status_events_farm_id_event_id ON v3_bird_status_events(farm_id, event_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_bird_status_events_farm_id_bird_id_effective_at_utc ON v3_bird_status_events(farm_id, bird_id, effective_at_utc)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_bird_correction_cases (case_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, bird_id TEXT NOT NULL, source_event_id TEXT NOT NULL, reserved_successor_event_id TEXT NOT NULL, proposed_status TEXT NOT NULL, requested_by_actor_id TEXT NOT NULL, opened_at_utc TEXT NOT NULL, reason TEXT NOT NULL, evidence_reference TEXT NOT NULL, FOREIGN KEY(farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, requested_by_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_bird_correction_cases_farm_id_case_id ON v3_bird_correction_cases(farm_id, case_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_bird_correction_cases_farm_id_bird_id ON v3_bird_correction_cases(farm_id, bird_id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_bird_correction_reviews (review_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, case_id TEXT NOT NULL, case_version INTEGER NOT NULL, decision_code TEXT NOT NULL, reviewed_by_actor_id TEXT NOT NULL, reviewed_at_utc TEXT NOT NULL, reason TEXT NOT NULL, evidence_reference TEXT NOT NULL, FOREIGN KEY(farm_id, case_id) REFERENCES v3_bird_correction_cases(farm_id, case_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, reviewed_by_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_bird_correction_reviews_farm_id_case_id_case_version ON v3_bird_correction_reviews(farm_id, case_id, case_version)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_bird_correction_reviews_farm_id_reviewed_by_actor_id ON v3_bird_correction_reviews(farm_id, reviewed_by_actor_id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_bird_correction_resolutions (resolution_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, case_id TEXT NOT NULL, case_version INTEGER NOT NULL, next_case_version INTEGER NOT NULL, action_code TEXT NOT NULL, resolved_by_actor_id TEXT NOT NULL, occurred_at_utc TEXT NOT NULL, reason TEXT NOT NULL, evidence_reference TEXT NOT NULL, FOREIGN KEY(farm_id, case_id) REFERENCES v3_bird_correction_cases(farm_id, case_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, resolved_by_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_bird_correction_resolutions_farm_id_case_id_case_version ON v3_bird_correction_resolutions(farm_id, case_id, case_version)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_bird_correction_resolutions_farm_id_resolved_by_actor_id ON v3_bird_correction_resolutions(farm_id, resolved_by_actor_id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_inventory_items (item_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, name TEXT NOT NULL, category_code TEXT NOT NULL, base_unit_code TEXT NOT NULL, unit_scale INTEGER NOT NULL, is_active INTEGER NOT NULL, FOREIGN KEY(farm_id) REFERENCES farms(farm_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_items_farm_id_item_id ON v3_inventory_items(farm_id, item_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_items_farm_id_name ON v3_inventory_items(farm_id, name)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_inventory_lots (lot_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, item_id TEXT NOT NULL, lot_code TEXT NOT NULL, expiry_date TEXT, quality_state TEXT NOT NULL, FOREIGN KEY(farm_id, item_id) REFERENCES v3_inventory_items(farm_id, item_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_lot_id ON v3_inventory_lots(farm_id, lot_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_item_id ON v3_inventory_lots(farm_id, item_id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_stock_movements (movement_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, item_id TEXT NOT NULL, lot_id TEXT, movement_type TEXT NOT NULL, quantity_delta_base_units INTEGER NOT NULL, occurred_at_utc TEXT NOT NULL, recorded_by_actor_id TEXT NOT NULL, source_type TEXT NOT NULL, source_id TEXT NOT NULL, idempotency_key TEXT NOT NULL, FOREIGN KEY(farm_id, item_id) REFERENCES v3_inventory_items(farm_id, item_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, lot_id) REFERENCES v3_inventory_lots(farm_id, lot_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, recorded_by_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_movement_id ON v3_stock_movements(farm_id, movement_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_item_id_occurred_at_utc ON v3_stock_movements(farm_id, item_id, occurred_at_utc)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_lot_id ON v3_stock_movements(farm_id, lot_id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS v3_stock_reversals (reversal_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, original_movement_id TEXT NOT NULL, inbound_movement_id TEXT NOT NULL, requester_actor_id TEXT NOT NULL, approver_actor_id TEXT NOT NULL, verifier_actor_id TEXT NOT NULL, requested_quantity_base_units INTEGER NOT NULL, counted_quantity_base_units INTEGER NOT NULL, condition_code TEXT NOT NULL, verified_at_utc TEXT NOT NULL, verification_method TEXT NOT NULL, evidence_reference TEXT NOT NULL, reason TEXT NOT NULL, created_at_utc TEXT NOT NULL, idempotency_key TEXT NOT NULL, payload_hash TEXT NOT NULL, FOREIGN KEY(farm_id, original_movement_id) REFERENCES v3_stock_movements(farm_id, movement_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, inbound_movement_id) REFERENCES v3_stock_movements(farm_id, movement_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, requester_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, approver_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(farm_id, verifier_actor_id) REFERENCES v3_local_actors(farm_id, actor_id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_reversals_farm_id_reversal_id ON v3_stock_reversals(farm_id, reversal_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_v3_stock_reversals_farm_id_original_movement_id ON v3_stock_reversals(farm_id, original_movement_id)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_reversals_farm_id_idempotency_key ON v3_stock_reversals(farm_id, idempotency_key)")
            val appendOnlyTables = listOf("v3_bird_status_events", "v3_bird_correction_cases", "v3_bird_correction_reviews", "v3_bird_correction_resolutions", "v3_stock_movements", "v3_stock_reversals")
            appendOnlyTables.forEach { table ->
                db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_\u0024{table}_append_only_update BEFORE UPDATE ON \u0024{table} BEGIN SELECT RAISE(ABORT, '\u0024{table} is append-only'); END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_\u0024{table}_append_only_delete BEFORE DELETE ON \u0024{table} BEGIN SELECT RAISE(ABORT, '\u0024{table} is append-only'); END")
            }
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c07_successor_event_guard BEFORE INSERT ON v3_bird_status_events WHEN EXISTS(SELECT 1 FROM v3_bird_correction_cases c WHERE c.farm_id=NEW.farm_id AND c.reserved_successor_event_id=NEW.event_id) BEGIN SELECT CASE WHEN NOT EXISTS(SELECT 1 FROM v3_bird_correction_cases c JOIN v3_bird_correction_reviews r ON r.farm_id=c.farm_id AND r.case_id=c.case_id WHERE c.farm_id=NEW.farm_id AND c.bird_id=NEW.bird_id AND c.reserved_successor_event_id=NEW.event_id AND c.proposed_status=NEW.status_code AND r.decision_code='APPROVE' AND r.reviewed_by_actor_id!=NEW.recorded_by_actor_id AND r.case_version=COALESCE((SELECT MAX(next_case_version) FROM v3_bird_correction_resolutions x WHERE x.farm_id=c.farm_id AND x.case_id=c.case_id),1) AND NEW.recorded_by_actor_id!=c.requested_by_actor_id AND EXISTS(SELECT 1 FROM v3_actor_role_grants g WHERE g.farm_id=NEW.farm_id AND g.actor_id=NEW.recorded_by_actor_id AND g.role_code='FARM_OWNER' AND g.revoked_at_utc IS NULL)) THEN RAISE(ABORT, 'C-07 successor requires current approved review and separate Farm Owner') END; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c07_review_after_resolution_guard BEFORE INSERT ON v3_bird_correction_reviews WHEN EXISTS(SELECT 1 FROM v3_bird_correction_resolutions r WHERE r.farm_id=NEW.farm_id AND r.case_id=NEW.case_id AND r.action_code='RESOLVE' AND r.next_case_version=NEW.case_version AND NOT EXISTS(SELECT 1 FROM v3_bird_correction_resolutions z WHERE z.farm_id=r.farm_id AND z.case_id=r.case_id AND z.action_code='REOPEN' AND z.next_case_version=NEW.case_version)) BEGIN SELECT RAISE(ABORT, 'C-07 resolved case must be explicitly reopened before another review') END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c07_reopen_guard BEFORE INSERT ON v3_bird_correction_resolutions WHEN NEW.action_code='REOPEN' BEGIN SELECT CASE WHEN NOT EXISTS(SELECT 1 FROM v3_bird_correction_resolutions r WHERE r.farm_id=NEW.farm_id AND r.case_id=NEW.case_id AND r.action_code='RESOLVE' AND r.next_case_version=NEW.case_version) THEN RAISE(ABORT, 'C-07 only a resolved case can be reopened') END; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c07_terminal_separation_guard BEFORE INSERT ON v3_bird_correction_resolutions WHEN NEW.action_code='RESOLVE' BEGIN SELECT CASE WHEN NOT EXISTS(SELECT 1 FROM v3_bird_correction_reviews r WHERE r.farm_id=NEW.farm_id AND r.case_id=NEW.case_id AND r.case_version=NEW.case_version AND r.decision_code='APPROVE' AND r.reviewed_by_actor_id!=NEW.resolved_by_actor_id) THEN RAISE(ABORT, 'C-07 Farm Owner must be independent from approving reviewer') END; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c10_requester_role_guard BEFORE INSERT ON v3_stock_reversals WHEN NOT EXISTS(SELECT 1 FROM v3_actor_role_grants g WHERE g.farm_id=NEW.farm_id AND g.actor_id=NEW.requester_actor_id AND g.revoked_at_utc IS NULL AND g.role_code IN ('FARM_OWNER','MANAGER','OPERATOR')) BEGIN SELECT RAISE(ABORT, 'C-10 requester role is not authorized') END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c07_case_insert_guard BEFORE INSERT ON v3_bird_correction_cases BEGIN SELECT CASE WHEN NOT EXISTS(SELECT 1 FROM v3_bird_status_events WHERE farm_id=NEW.farm_id AND event_id=NEW.source_event_id AND bird_id=NEW.bird_id) THEN RAISE(ABORT, 'C-07 source event mismatch') WHEN EXISTS(SELECT 1 FROM v3_bird_status_events WHERE farm_id=NEW.farm_id AND event_id=NEW.reserved_successor_event_id) THEN RAISE(ABORT, 'C-07 successor id already used') WHEN NOT EXISTS(SELECT 1 FROM v3_local_actors WHERE farm_id=NEW.farm_id AND actor_id=NEW.requested_by_actor_id AND is_active=1) THEN RAISE(ABORT, 'C-07 requester inactive') END; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c07_review_guard BEFORE INSERT ON v3_bird_correction_reviews BEGIN SELECT CASE WHEN NEW.decision_code NOT IN ('APPROVE','REJECT') THEN RAISE(ABORT, 'C-07 invalid review decision') WHEN NEW.case_version != COALESCE((SELECT MAX(next_case_version) FROM v3_bird_correction_resolutions WHERE farm_id=NEW.farm_id AND case_id=NEW.case_id),1) THEN RAISE(ABORT, 'C-07 stale review version') WHEN NOT EXISTS(SELECT 1 FROM v3_bird_correction_cases c WHERE c.farm_id=NEW.farm_id AND c.case_id=NEW.case_id AND c.requested_by_actor_id != NEW.reviewed_by_actor_id) THEN RAISE(ABORT, 'C-07 self review blocked') WHEN NOT EXISTS(SELECT 1 FROM v3_local_actors a JOIN v3_actor_role_grants g ON g.farm_id=a.farm_id AND g.actor_id=a.actor_id WHERE a.farm_id=NEW.farm_id AND a.actor_id=NEW.reviewed_by_actor_id AND a.is_active=1 AND g.revoked_at_utc IS NULL AND g.role_code IN ('FARM_OWNER','MANAGER')) THEN RAISE(ABORT, 'C-07 reviewer unauthorized') END; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c07_resolution_guard BEFORE INSERT ON v3_bird_correction_resolutions BEGIN SELECT CASE WHEN NEW.action_code NOT IN ('RESOLVE','REOPEN') THEN RAISE(ABORT, 'C-07 invalid resolution action') WHEN NEW.case_version != COALESCE((SELECT MAX(next_case_version) FROM v3_bird_correction_resolutions WHERE farm_id=NEW.farm_id AND case_id=NEW.case_id),1) THEN RAISE(ABORT, 'C-07 stale resolution version') WHEN NOT EXISTS(SELECT 1 FROM v3_actor_role_grants g JOIN v3_local_actors a ON a.farm_id=g.farm_id AND a.actor_id=g.actor_id WHERE g.farm_id=NEW.farm_id AND g.actor_id=NEW.resolved_by_actor_id AND g.role_code='FARM_OWNER' AND g.revoked_at_utc IS NULL AND a.is_active=1) THEN RAISE(ABORT, 'C-07 resolver must be active Farm Owner') WHEN NEW.action_code='RESOLVE' AND NOT EXISTS(SELECT 1 FROM v3_bird_correction_reviews r WHERE r.farm_id=NEW.farm_id AND r.case_id=NEW.case_id AND r.case_version=NEW.case_version AND r.decision_code='APPROVE') THEN RAISE(ABORT, 'C-07 resolution requires fresh approved review') WHEN NEW.action_code='REOPEN' AND NEW.next_case_version != NEW.case_version+1 THEN RAISE(ABORT, 'C-07 reopen must increment case version') END; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_v3_c10_reversal_guard BEFORE INSERT ON v3_stock_reversals BEGIN SELECT CASE WHEN NEW.requester_actor_id=NEW.approver_actor_id OR NEW.requester_actor_id=NEW.verifier_actor_id OR NEW.approver_actor_id=NEW.verifier_actor_id THEN RAISE(ABORT, 'C-10 requires three distinct actor identities') WHEN NEW.requested_quantity_base_units<=0 OR NEW.counted_quantity_base_units<NEW.requested_quantity_base_units THEN RAISE(ABORT, 'C-10 physical count is insufficient') WHEN NEW.condition_code!='USABLE' OR length(trim(NEW.evidence_reference))=0 OR length(trim(NEW.verification_method))=0 OR length(trim(NEW.reason))=0 THEN RAISE(ABORT, 'C-10 physical evidence incomplete or unusable') WHEN NOT EXISTS(SELECT 1 FROM v3_local_actors WHERE farm_id=NEW.farm_id AND actor_id=NEW.requester_actor_id AND is_active=1) OR NOT EXISTS(SELECT 1 FROM v3_local_actors WHERE farm_id=NEW.farm_id AND actor_id=NEW.approver_actor_id AND is_active=1) OR NOT EXISTS(SELECT 1 FROM v3_local_actors WHERE farm_id=NEW.farm_id AND actor_id=NEW.verifier_actor_id AND is_active=1) THEN RAISE(ABORT, 'C-10 actors must be active') WHEN NOT EXISTS(SELECT 1 FROM v3_actor_role_grants g WHERE g.farm_id=NEW.farm_id AND g.actor_id=NEW.approver_actor_id AND g.revoked_at_utc IS NULL AND (g.role_code='FARM_OWNER' OR (g.role_code='MANAGER' AND g.authorization_scope='OWNER'))) THEN RAISE(ABORT, 'C-10 approver lacks Owner authority') WHEN NOT EXISTS(SELECT 1 FROM v3_actor_role_grants g WHERE g.farm_id=NEW.farm_id AND g.actor_id=NEW.verifier_actor_id AND g.revoked_at_utc IS NULL AND g.role_code='PHYSICAL_VERIFIER') THEN RAISE(ABORT, 'C-10 verifier role missing') WHEN NOT EXISTS(SELECT 1 FROM v3_stock_movements o JOIN v3_stock_movements i ON i.farm_id=o.farm_id AND i.item_id=o.item_id AND i.lot_id IS o.lot_id WHERE o.farm_id=NEW.farm_id AND o.movement_id=NEW.original_movement_id AND o.movement_type='VACCINATION_USAGE' AND o.quantity_delta_base_units<0 AND i.movement_id=NEW.inbound_movement_id AND i.movement_type='REVERSAL_INBOUND' AND i.quantity_delta_base_units=NEW.requested_quantity_base_units) THEN RAISE(ABORT, 'C-10 original/inbound movement mismatch') WHEN NEW.requested_quantity_base_units + COALESCE((SELECT SUM(requested_quantity_base_units) FROM v3_stock_reversals WHERE farm_id=NEW.farm_id AND original_movement_id=NEW.original_movement_id),0) > ABS((SELECT quantity_delta_base_units FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND movement_id=NEW.original_movement_id)) THEN RAISE(ABORT, 'C-10 cumulative reversal exceeds original usage') WHEN EXISTS(SELECT 1 FROM v3_stock_movements o JOIN v3_inventory_lots l ON l.farm_id=o.farm_id AND l.lot_id=o.lot_id WHERE o.farm_id=NEW.farm_id AND o.movement_id=NEW.original_movement_id AND (l.quality_state!='USABLE' OR (l.expiry_date IS NOT NULL AND l.expiry_date < substr(NEW.verified_at_utc,1,10)))) THEN RAISE(ABORT, 'C-10 lot is expired or unusable') END; END")
        }
    }

    @Provides
    @Singleton
    fun provideGfmDatabase(@ApplicationContext context: Context): GfmDatabase {
        return Room.databaseBuilder(
            context,
            GfmDatabase::class.java,
            "gfm_farm_offline.db"
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .openHelperFactory(ForeignKeyEnforcingOpenHelperFactory())
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL("PRAGMA foreign_keys = ON;")
                    GfmSchemaContract.installTriggersViewsAndGuards(db)
                }

                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    db.execSQL("PRAGMA foreign_keys = ON;")
                    GfmSchemaContract.installTriggersViewsAndGuards(db)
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
    @Provides fun provideCanonicalDao(db: GfmDatabase): GfmV3Dao = db.canonicalDao()
}



@Dao
interface GfmV3Dao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertActor(entity: V3LocalActorEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertRoleGrant(entity: V3ActorRoleGrantEntity)
    @Query("SELECT * FROM v3_local_actors WHERE farm_id=:farmId AND actor_id=:actorId AND is_active=1 LIMIT 1") suspend fun getActiveActor(farmId:String, actorId:String): V3LocalActorEntity?
    @Query("SELECT EXISTS(SELECT 1 FROM v3_actor_role_grants WHERE farm_id=:farmId AND actor_id=:actorId AND role_code=:roleCode AND revoked_at_utc IS NULL AND (authorization_scope=:scope OR :scope='ANY'))") suspend fun hasRole(farmId:String, actorId:String, roleCode:String, scope:String="ANY"): Boolean
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertStatusEvent(entity: V3BirdStatusEventEntity)
    @Query("SELECT * FROM v3_bird_status_events WHERE farm_id=:farmId AND event_id=:eventId LIMIT 1") suspend fun getStatusEvent(farmId:String,eventId:String): V3BirdStatusEventEntity?
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertCorrectionCase(entity: V3BirdCorrectionCaseEntity)
    @Query("SELECT * FROM v3_bird_correction_cases WHERE farm_id=:farmId AND case_id=:caseId LIMIT 1") suspend fun getCorrectionCase(farmId:String,caseId:String): V3BirdCorrectionCaseEntity?
    @Query("SELECT COALESCE(MAX(next_case_version),1) FROM v3_bird_correction_resolutions WHERE farm_id=:farmId AND case_id=:caseId") suspend fun currentCaseVersion(farmId:String,caseId:String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertCorrectionReview(entity: V3BirdCorrectionReviewEntity)
    @Query("SELECT * FROM v3_bird_correction_reviews WHERE farm_id=:farmId AND case_id=:caseId AND case_version=:version ORDER BY reviewed_at_utc DESC LIMIT 1") suspend fun latestReview(farmId:String,caseId:String,version:Int): V3BirdCorrectionReviewEntity?
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertCorrectionResolution(entity: V3BirdCorrectionResolutionEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertInventoryItem(entity: V3InventoryItemEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertInventoryLot(entity: V3InventoryLotEntity)
    @Query("SELECT * FROM v3_inventory_lots WHERE farm_id=:farmId AND lot_id=:lotId LIMIT 1") suspend fun getInventoryLot(farmId:String,lotId:String): V3InventoryLotEntity?
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertStockMovement(entity: V3StockMovementEntity)
    @Query("SELECT * FROM v3_stock_movements WHERE farm_id=:farmId AND movement_id=:movementId LIMIT 1") suspend fun getStockMovement(farmId:String,movementId:String): V3StockMovementEntity?
    @Query("SELECT COALESCE(SUM(requested_quantity_base_units),0) FROM v3_stock_reversals WHERE farm_id=:farmId AND original_movement_id=:movementId") suspend fun reversedQuantity(farmId:String,movementId:String): Long
    @Query("SELECT * FROM v3_stock_reversals WHERE farm_id=:farmId AND idempotency_key=:key LIMIT 1") suspend fun getReversalByIdempotencyKey(farmId:String,key:String): V3StockReversalEntity?
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertStockReversal(entity: V3StockReversalEntity)
    @Query("SELECT COALESCE(SUM(quantity_delta_base_units),0) FROM v3_stock_movements WHERE farm_id=:farmId AND item_id=:itemId") suspend fun itemBalanceBaseUnits(farmId:String,itemId:String): Long
    @Query("SELECT COALESCE(SUM(quantity_delta_base_units),0) FROM v3_stock_movements WHERE farm_id=:farmId AND lot_id=:lotId") suspend fun lotBalanceBaseUnits(farmId:String,lotId:String): Long
    @Query("SELECT * FROM v3_stock_movements WHERE farm_id=:farmId ORDER BY occurred_at_utc DESC") fun observeStockMovements(farmId:String): Flow<List<V3StockMovementEntity>>
}
