-- Incremental SQL Migration: GFM Android v2.0.0 -> v2.0.1
-- Upgrades an existing v2.0.0 SQLite database with the tightened C-07 review guard
-- and newly enforced lineage, PO-06, Hatch, Health XOR, and Inventory feeding triggers
-- without altering or deleting existing table rows.

PRAGMA foreign_keys = ON;

-- 1. Recreate tightened C-07 review guard (explicit non-null active non-OBSERVER reviewer,
--    terminal transition APPROVED/REJECTED only, no self-approval, active FARM_OWNER for DECEASED)
DROP TRIGGER IF EXISTS trg_c07_correction_review_guard;

CREATE TRIGGER trg_c07_correction_review_guard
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

-- 2. Bird lineage self-parent & distinct Sire/Dam triggers (idempotent)
CREATE TRIGGER IF NOT EXISTS trg_birds_lineage_guard_insert
BEFORE INSERT ON birds
WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
  OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
  OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
BEGIN
    SELECT RAISE(ABORT, 'Pedigree violation: bird cannot parent itself and Sire/Dam must be distinct');
END;

CREATE TRIGGER IF NOT EXISTS trg_birds_lineage_guard_update
BEFORE UPDATE ON birds
WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
  OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
  OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
BEGIN
    SELECT RAISE(ABORT, 'Pedigree violation: bird cannot parent itself and Sire/Dam must be distinct');
END;

-- 3. PO-06 Breeding & Parentage guards (idempotent)
CREATE TRIGGER IF NOT EXISTS trg_po06_pairings_distinct_parents_insert
BEFORE INSERT ON pairings
WHEN NEW.sire_bird_id = NEW.dam_bird_id
BEGIN
    SELECT RAISE(ABORT, 'PO-06 violation: pairing requires distinct Sire and Dam birds');
END;

CREATE TRIGGER IF NOT EXISTS trg_po06_pairings_distinct_parents_update
BEFORE UPDATE ON pairings
WHEN NEW.sire_bird_id = NEW.dam_bird_id
BEGIN
    SELECT RAISE(ABORT, 'PO-06 violation: pairing requires distinct Sire and Dam birds');
END;

CREATE TRIGGER IF NOT EXISTS trg_po06_observed_breeding_events_append_only_update
BEFORE UPDATE ON observed_breeding_events
BEGIN
    SELECT RAISE(ABORT, 'PO-06 violation: observed_breeding_events is append-only (duplicates must not be merged)');
END;

CREATE TRIGGER IF NOT EXISTS trg_po06_observed_breeding_events_append_only_delete
BEFORE DELETE ON observed_breeding_events
BEGIN
    SELECT RAISE(ABORT, 'PO-06 violation: observed_breeding_events is append-only (events must not be deleted)');
END;

CREATE TRIGGER IF NOT EXISTS trg_po06_parentage_distinct_insert
BEFORE INSERT ON parentage_assertions
WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
  OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
  OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
BEGIN
    SELECT RAISE(ABORT, 'PO-06 violation: parentage assertion cannot self-parent or reuse Sire/Dam');
END;

CREATE TRIGGER IF NOT EXISTS trg_po06_parentage_distinct_update
BEFORE UPDATE ON parentage_assertions
WHEN (NEW.sire_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.bird_id)
  OR (NEW.dam_bird_id IS NOT NULL AND NEW.dam_bird_id = NEW.bird_id)
  OR (NEW.sire_bird_id IS NOT NULL AND NEW.dam_bird_id IS NOT NULL AND NEW.sire_bird_id = NEW.dam_bird_id)
BEGIN
    SELECT RAISE(ABORT, 'PO-06 violation: parentage assertion cannot self-parent or reuse Sire/Dam');
END;

-- 4. Hatch consistency triggers (idempotent)
CREATE TRIGGER IF NOT EXISTS trg_egg_collection_lots_non_negative
BEFORE INSERT ON egg_collection_lots
WHEN NEW.egg_count < 0
BEGIN
    SELECT RAISE(ABORT, 'Hatch violation: egg_count cannot be negative');
END;

CREATE TRIGGER IF NOT EXISTS trg_egg_collection_lots_non_negative_update
BEFORE UPDATE ON egg_collection_lots
WHEN NEW.egg_count < 0
BEGIN
    SELECT RAISE(ABORT, 'Hatch violation: egg_count cannot be negative');
END;

CREATE TRIGGER IF NOT EXISTS trg_incubation_cycles_terminal_guard
BEFORE UPDATE ON incubation_cycles
WHEN OLD.status IN ('COMPLETED', 'ABORTED') AND NEW.status != OLD.status
BEGIN
    SELECT RAISE(ABORT, 'Hatch policy guard: COMPLETED and ABORTED incubation cycles cannot change status');
END;

CREATE TRIGGER IF NOT EXISTS trg_candling_sessions_non_negative
BEFORE INSERT ON candling_sessions
WHEN NEW.fertile_count < 0 OR NEW.infertile_count < 0 OR NEW.early_dead_count < 0
BEGIN
    SELECT RAISE(ABORT, 'Hatch violation: candling counts cannot be negative');
END;

CREATE TRIGGER IF NOT EXISTS trg_candling_sessions_non_negative_update
BEFORE UPDATE ON candling_sessions
WHEN NEW.fertile_count < 0 OR NEW.infertile_count < 0 OR NEW.early_dead_count < 0
BEGIN
    SELECT RAISE(ABORT, 'Hatch violation: candling counts cannot be negative');
END;

CREATE TRIGGER IF NOT EXISTS trg_hatch_batches_count_consistency_insert
BEFORE INSERT ON hatch_batches
WHEN NEW.eggs_set < 0
  OR NEW.chicks_hatched < 0
  OR NEW.unhatched_count < 0
  OR (NEW.chicks_hatched + NEW.unhatched_count) > NEW.eggs_set
BEGIN
    SELECT RAISE(ABORT, 'Hatch consistency violation: chicks_hatched + unhatched_count cannot exceed eggs_set');
END;

CREATE TRIGGER IF NOT EXISTS trg_hatch_batches_count_consistency_update
BEFORE UPDATE ON hatch_batches
WHEN NEW.eggs_set < 0
  OR NEW.chicks_hatched < 0
  OR NEW.unhatched_count < 0
  OR (NEW.chicks_hatched + NEW.unhatched_count) > NEW.eggs_set
BEGIN
    SELECT RAISE(ABORT, 'Hatch consistency violation: chicks_hatched + unhatched_count cannot exceed eggs_set');
END;

-- 5. Health XOR subject continuity triggers (idempotent)
CREATE TRIGGER IF NOT EXISTS trg_health_subjects_xor_insert
BEFORE INSERT ON health_subjects
WHEN NOT (
    (NEW.subject_type = 'BIRD' AND NEW.bird_id IS NOT NULL AND NEW.cohort_id IS NULL) OR
    (NEW.subject_type = 'CHICK_COHORT' AND NEW.cohort_id IS NOT NULL AND NEW.bird_id IS NULL)
)
BEGIN
    SELECT RAISE(ABORT, 'Health subject XOR violation: BIRD requires bird_id only; CHICK_COHORT requires cohort_id only');
END;

CREATE TRIGGER IF NOT EXISTS trg_health_subjects_xor_update
BEFORE UPDATE ON health_subjects
WHEN NOT (
    (NEW.subject_type = 'BIRD' AND NEW.bird_id IS NOT NULL AND NEW.cohort_id IS NULL) OR
    (NEW.subject_type = 'CHICK_COHORT' AND NEW.cohort_id IS NOT NULL AND NEW.bird_id IS NULL)
)
BEGIN
    SELECT RAISE(ABORT, 'Health subject XOR violation: BIRD requires bird_id only; CHICK_COHORT requires cohort_id only');
END;

-- 6. Inventory feeding positive-quantity triggers (idempotent)
CREATE TRIGGER IF NOT EXISTS trg_feeding_records_positive_qty
BEFORE INSERT ON feeding_records
WHEN NEW.quantity_fed <= 0.0
BEGIN
    SELECT RAISE(ABORT, 'Inventory violation: feeding quantity_fed must be positive');
END;

CREATE TRIGGER IF NOT EXISTS trg_feeding_records_positive_qty_update
BEFORE UPDATE ON feeding_records
WHEN NEW.quantity_fed <= 0.0
BEGIN
    SELECT RAISE(ABORT, 'Inventory violation: feeding quantity_fed must be positive');
END;

