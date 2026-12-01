-- GFM Implementation SQLite Schema & Trigger Contract (Derived for Room + SQLite 3.40+)
-- NOTE: Canonical DEP-014 v0.5.6.10 DDL (candidate_v0.5.6.10/workstreams/01-data-model/04_proposed_sqlite_ddl.sql)
-- was not included in the provided source attachments; this schema implements all documented
-- core, C-07, PO-06, Hatch, Health, C-10, Assets, and C-11 boundaries and must be diff-verified
-- against canonical DEP-014 DDL prior to schema freeze.

PRAGMA foreign_keys = ON;

-- ============================================================================
-- 1. CORE FOUNDATION (Scoping, People, Idempotency, Audit, Reminders, Custom Fields)
-- ============================================================================

CREATE TABLE IF NOT EXISTS farms (
    farm_id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL,
    location TEXT NOT NULL DEFAULT '',
    created_at_utc TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS persons (
    person_id TEXT PRIMARY KEY NOT NULL,
    full_name TEXT NOT NULL,
    contact_note TEXT NOT NULL DEFAULT '',
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
    created_at_utc TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS farm_person_links (
    farm_id TEXT NOT NULL,
    person_id TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('FARM_OWNER', 'MANAGER', 'HANDLER', 'VET_TECH', 'OBSERVER')),
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
    assigned_at_utc TEXT NOT NULL,
    PRIMARY KEY (farm_id, person_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (person_id) REFERENCES persons(person_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS idempotency_records (
    farm_id TEXT NOT NULL,
    idempotency_key TEXT NOT NULL,
    operation_type TEXT NOT NULL,
    target_entity_id TEXT NOT NULL,
    created_at_utc TEXT NOT NULL,
    PRIMARY KEY (farm_id, idempotency_key),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS attachments (
    attachment_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    local_uri TEXT NOT NULL,
    sha256_hex TEXT NOT NULL,
    mime_type TEXT NOT NULL,
    created_at_utc TEXT NOT NULL,
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS activity_logs (
    activity_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    actor_person_id TEXT,
    module_name TEXT NOT NULL,
    summary TEXT NOT NULL,
    occurred_at_utc TEXT NOT NULL,
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, actor_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS audit_logs (
    audit_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    actor_person_id TEXT,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    action TEXT NOT NULL,
    detail_json TEXT NOT NULL,
    created_at_utc TEXT NOT NULL,
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TRIGGER IF NOT EXISTS trg_audit_logs_append_only_update
BEFORE UPDATE ON audit_logs
BEGIN
    SELECT RAISE(ABORT, 'audit_logs is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_audit_logs_append_only_delete
BEFORE DELETE ON audit_logs
BEGIN
    SELECT RAISE(ABORT, 'audit_logs is append-only');
END;

CREATE TABLE IF NOT EXISTS reminders (
    reminder_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    module_name TEXT NOT NULL,
    target_entity_id TEXT NOT NULL,
    title TEXT NOT NULL,
    due_at_utc TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'COMPLETED', 'DISMISSED')),
    UNIQUE (farm_id, reminder_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS reminder_deliveries (
    delivery_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    reminder_id TEXT NOT NULL,
    delivered_at_utc TEXT NOT NULL,
    channel TEXT NOT NULL,
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, reminder_id) REFERENCES reminders(farm_id, reminder_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS custom_field_definitions (
    field_def_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    field_key TEXT NOT NULL,
    field_label TEXT NOT NULL,
    field_type TEXT NOT NULL CHECK (field_type IN ('TEXT', 'NUMBER', 'DATE', 'BOOLEAN')),
    UNIQUE (farm_id, entity_type, field_key),
    UNIQUE (farm_id, field_def_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS custom_field_values (
    field_value_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    field_def_id TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    value_text TEXT NOT NULL,
    updated_at_utc TEXT NOT NULL,
    UNIQUE (farm_id, field_def_id, entity_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, field_def_id) REFERENCES custom_field_definitions(farm_id, field_def_id) ON DELETE RESTRICT
);

-- ============================================================================
-- 2. BREEDS, BLOODLINES & BIRD MANAGEMENT (C-07)
-- ============================================================================

CREATE TABLE IF NOT EXISTS breeds (
    breed_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    name TEXT NOT NULL,
    origin_note TEXT NOT NULL DEFAULT '',
    UNIQUE (farm_id, name),
    UNIQUE (farm_id, breed_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS bloodlines (
    bloodline_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    breed_id TEXT,
    name TEXT NOT NULL,
    lineage_note TEXT NOT NULL DEFAULT '',
    UNIQUE (farm_id, name),
    UNIQUE (farm_id, bloodline_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, breed_id) REFERENCES breeds(farm_id, breed_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS birds (
    bird_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    wing_band TEXT NOT NULL,
    leg_band TEXT NOT NULL DEFAULT '',
    call_name TEXT NOT NULL,
    sex TEXT NOT NULL CHECK (sex IN ('MALE', 'FEMALE', 'UNKNOWN')),
    hatch_date_utc TEXT,
    breed_id TEXT,
    sire_bird_id TEXT,
    dam_bird_id TEXT,
    plumage_color TEXT NOT NULL DEFAULT '',
    comb_type TEXT NOT NULL DEFAULT '',
    notes TEXT NOT NULL DEFAULT '',
    created_at_utc TEXT NOT NULL,
    CHECK (sire_bird_id IS NULL OR sire_bird_id != bird_id),
    CHECK (dam_bird_id IS NULL OR dam_bird_id != bird_id),
    CHECK (sire_bird_id IS NULL OR dam_bird_id IS NULL OR sire_bird_id != dam_bird_id),
    UNIQUE (farm_id, bird_id),
    UNIQUE (farm_id, wing_band),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, breed_id) REFERENCES breeds(farm_id, breed_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, sire_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, dam_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS bird_bloodline_assignments (
    assignment_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    bird_id TEXT NOT NULL,
    bloodline_id TEXT NOT NULL,
    percentage REAL NOT NULL CHECK (percentage > 0.0 AND percentage <= 100.0),
    FOREIGN KEY (farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, bloodline_id) REFERENCES bloodlines(farm_id, bloodline_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS bird_status_events (
    event_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    bird_id TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'BREEDING', 'QUARANTINE', 'SOLD', 'TRANSFERRED', 'DECEASED', 'MISSING')),
    effective_at_utc TEXT NOT NULL,
    recorded_by_person_id TEXT NOT NULL,
    reason TEXT NOT NULL,
    is_correction_successor INTEGER NOT NULL DEFAULT 0 CHECK (is_correction_successor IN (0, 1)),
    supersedes_event_id TEXT,
    UNIQUE (farm_id, bird_id, event_id),
    FOREIGN KEY (farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, recorded_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, bird_id, supersedes_event_id) REFERENCES bird_status_events(farm_id, bird_id, event_id) ON DELETE RESTRICT
);

CREATE TRIGGER IF NOT EXISTS trg_bird_status_events_append_only_update
BEFORE UPDATE ON bird_status_events
BEGIN
    SELECT RAISE(ABORT, 'bird_status_events is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_bird_status_events_append_only_delete
BEFORE DELETE ON bird_status_events
BEGIN
    SELECT RAISE(ABORT, 'bird_status_events is append-only');
END;

CREATE TABLE IF NOT EXISTS bird_correction_cases (
    case_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    bird_id TEXT NOT NULL,
    source_event_id TEXT NOT NULL,
    proposed_status TEXT NOT NULL CHECK (proposed_status IN ('ACTIVE', 'BREEDING', 'QUARANTINE', 'SOLD', 'TRANSFERRED', 'DECEASED', 'MISSING')),
    reason TEXT NOT NULL,
    requested_by_person_id TEXT NOT NULL,
    requested_at_utc TEXT NOT NULL,
    case_state TEXT NOT NULL CHECK (case_state IN ('OPEN', 'CONFLICT_ESCALATED', 'APPROVED', 'REJECTED')),
    reviewed_by_person_id TEXT,
    reviewed_at_utc TEXT,
    review_note TEXT,
    reserved_successor_event_id TEXT NOT NULL UNIQUE,
    FOREIGN KEY (farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, bird_id, source_event_id) REFERENCES bird_status_events(farm_id, bird_id, event_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, requested_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, reviewed_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

-- C-07 Reserved successor event ID protection:
-- 1) Case cannot reserve an event_id that already exists in bird_status_events
CREATE TRIGGER IF NOT EXISTS trg_c07_case_reserve_unused_event_id
BEFORE INSERT ON bird_correction_cases
WHEN EXISTS (SELECT 1 FROM bird_status_events WHERE event_id = NEW.reserved_successor_event_id)
BEGIN
    SELECT RAISE(ABORT, 'C-07 violation: reserved_successor_event_id already exists');
END;

-- 1b) New correction case must start OPEN or CONFLICT_ESCALATED with an active requester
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

-- 2) Ordinary status events cannot consume an event_id reserved by a correction case
CREATE TRIGGER IF NOT EXISTS trg_c07_ordinary_event_cannot_use_reserved_id
BEFORE INSERT ON bird_status_events
WHEN NEW.is_correction_successor = 0
  AND EXISTS (SELECT 1 FROM bird_correction_cases WHERE reserved_successor_event_id = NEW.event_id)
BEGIN
    SELECT RAISE(ABORT, 'C-07 violation: ordinary status event cannot use reserved successor event ID');
END;

-- 3) Correction successor event must match an APPROVED case for the same farm_id and bird_id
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

-- 4) C-07 Correction review rules:
--    - No requester self-approval
--    - Terminal DECEASED transition requires FARM_OWNER
--    - Immutable core fields & terminal case states (APPROVED/REJECTED cannot be mutated)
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

CREATE TRIGGER IF NOT EXISTS trg_c07_correction_case_no_delete
BEFORE DELETE ON bird_correction_cases
BEGIN
    SELECT RAISE(ABORT, 'C-07 violation: bird_correction_cases cannot be deleted');
END;

-- Last valid status projection during unresolved conflict:
-- Considers latest bird_status_events per bird; ignores unapproved correction cases.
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

-- ============================================================================
-- 3. BREEDING & PAIRING (PO-06)
-- ============================================================================

CREATE TABLE IF NOT EXISTS pairings (
    pairing_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    sire_bird_id TEXT NOT NULL,
    dam_bird_id TEXT NOT NULL,
    pen_label TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    start_date_utc TEXT NOT NULL,
    end_date_utc TEXT,
    overlap_warning_acknowledged INTEGER NOT NULL DEFAULT 0 CHECK (overlap_warning_acknowledged IN (0, 1)),
    notes TEXT NOT NULL DEFAULT '',
    CHECK (sire_bird_id != dam_bird_id),
    UNIQUE (farm_id, pairing_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, sire_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, dam_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS observed_breeding_events (
    breeding_event_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    pairing_id TEXT NOT NULL,
    observed_at_utc TEXT NOT NULL,
    observer_person_id TEXT NOT NULL,
    observation_note TEXT NOT NULL,
    FOREIGN KEY (farm_id, pairing_id) REFERENCES pairings(farm_id, pairing_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, observer_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS parentage_assertions (
    assertion_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    bird_id TEXT NOT NULL,
    sire_bird_id TEXT,
    dam_bird_id TEXT,
    evidence_type TEXT NOT NULL CHECK (evidence_type IN ('PEDIGREE_RECORD', 'DNA_TEST', 'CONTROLLED_PEN_RECORD')),
    verified_by_person_id TEXT NOT NULL,
    verified_at_utc TEXT NOT NULL,
    UNIQUE (farm_id, bird_id),
    FOREIGN KEY (farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, sire_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, dam_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, verified_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS coi_snapshots (
    coi_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    sire_bird_id TEXT NOT NULL,
    dam_bird_id TEXT NOT NULL,
    coi_percentage REAL NOT NULL CHECK (coi_percentage >= 0.0 AND coi_percentage <= 100.0),
    generations_evaluated INTEGER NOT NULL,
    calculated_at_utc TEXT NOT NULL,
    FOREIGN KEY (farm_id, sire_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, dam_bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT
);

-- ============================================================================
-- 4. EGG & HATCH MANAGEMENT (Append-Only Cohort Count Ledger)
-- ============================================================================

CREATE TABLE IF NOT EXISTS egg_collection_lots (
    lot_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    pairing_id TEXT,
    collected_date_utc TEXT NOT NULL,
    egg_count INTEGER NOT NULL CHECK (egg_count >= 0),
    storage_location TEXT NOT NULL DEFAULT '',
    notes TEXT NOT NULL DEFAULT '',
    UNIQUE (farm_id, lot_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, pairing_id) REFERENCES pairings(farm_id, pairing_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS egg_records (
    egg_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    lot_id TEXT NOT NULL,
    egg_code TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('STORED', 'INCUBATING', 'FERTILE', 'INFERTILE', 'CRACKED', 'HATCHED', 'DISCARDED')),
    weight_grams REAL,
    UNIQUE (farm_id, lot_id, egg_code),
    UNIQUE (farm_id, egg_id),
    FOREIGN KEY (farm_id, lot_id) REFERENCES egg_collection_lots(farm_id, lot_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS incubation_cycles (
    cycle_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    incubator_name TEXT NOT NULL,
    started_at_utc TEXT NOT NULL,
    expected_hatch_utc TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'LOCKDOWN', 'COMPLETED', 'ABORTED')),
    UNIQUE (farm_id, cycle_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TRIGGER IF NOT EXISTS trg_incubation_cycles_terminal_guard
BEFORE UPDATE ON incubation_cycles
WHEN OLD.status IN ('COMPLETED', 'ABORTED') AND NEW.status != OLD.status
BEGIN
    SELECT RAISE(ABORT, 'Hatch policy guard: COMPLETED and ABORTED incubation cycles cannot change status');
END;

CREATE TABLE IF NOT EXISTS candling_sessions (
    session_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    cycle_id TEXT NOT NULL,
    candled_at_utc TEXT NOT NULL,
    fertile_count INTEGER NOT NULL CHECK (fertile_count >= 0),
    infertile_count INTEGER NOT NULL CHECK (infertile_count >= 0),
    early_dead_count INTEGER NOT NULL CHECK (early_dead_count >= 0),
    notes TEXT NOT NULL DEFAULT '',
    FOREIGN KEY (farm_id, cycle_id) REFERENCES incubation_cycles(farm_id, cycle_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS hatch_batches (
    batch_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    cycle_id TEXT NOT NULL,
    hatched_at_utc TEXT NOT NULL,
    eggs_set INTEGER NOT NULL CHECK (eggs_set >= 0),
    chicks_hatched INTEGER NOT NULL CHECK (chicks_hatched >= 0),
    unhatched_count INTEGER NOT NULL CHECK (unhatched_count >= 0),
    CHECK (chicks_hatched + unhatched_count <= eggs_set),
    UNIQUE (farm_id, batch_id),
    FOREIGN KEY (farm_id, cycle_id) REFERENCES incubation_cycles(farm_id, cycle_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS chick_cohorts (
    cohort_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    batch_id TEXT NOT NULL,
    cohort_label TEXT NOT NULL,
    created_at_utc TEXT NOT NULL,
    UNIQUE (farm_id, cohort_id),
    FOREIGN KEY (farm_id, batch_id) REFERENCES hatch_batches(farm_id, batch_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS chick_cohort_count_events (
    event_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    cohort_id TEXT NOT NULL,
    event_type TEXT NOT NULL CHECK (event_type IN ('INITIAL_HATCH', 'MORTALITY', 'INDIVIDUAL_IDENTIFICATION', 'ADJUSTMENT')),
    delta_count INTEGER NOT NULL,
    occurred_at_utc TEXT NOT NULL,
    note TEXT NOT NULL,
    FOREIGN KEY (farm_id, cohort_id) REFERENCES chick_cohorts(farm_id, cohort_id) ON DELETE RESTRICT
);

CREATE TRIGGER IF NOT EXISTS trg_cohort_count_events_append_only_update
BEFORE UPDATE ON chick_cohort_count_events
BEGIN
    SELECT RAISE(ABORT, 'chick_cohort_count_events is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_cohort_count_events_append_only_delete
BEFORE DELETE ON chick_cohort_count_events
BEGIN
    SELECT RAISE(ABORT, 'chick_cohort_count_events is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_cohort_count_non_negative
BEFORE INSERT ON chick_cohort_count_events
WHEN (
    COALESCE((SELECT SUM(delta_count) FROM chick_cohort_count_events WHERE farm_id = NEW.farm_id AND cohort_id = NEW.cohort_id), 0)
    + NEW.delta_count
) < 0
BEGIN
    SELECT RAISE(ABORT, 'Cohort count cannot become negative');
END;

CREATE TABLE IF NOT EXISTS bird_cohort_memberships (
    membership_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    bird_id TEXT NOT NULL,
    cohort_id TEXT NOT NULL,
    identified_at_utc TEXT NOT NULL,
    UNIQUE (farm_id, bird_id),
    FOREIGN KEY (farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, cohort_id) REFERENCES chick_cohorts(farm_id, cohort_id) ON DELETE RESTRICT
);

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

-- ============================================================================
-- 5. HEALTH & VACCINATION (Closed/Voided Reopen Guard)
-- ============================================================================

CREATE TABLE IF NOT EXISTS health_subjects (
    subject_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    subject_type TEXT NOT NULL CHECK (subject_type IN ('BIRD', 'CHICK_COHORT')),
    bird_id TEXT,
    cohort_id TEXT,
    created_at_utc TEXT NOT NULL,
    CHECK (
        (subject_type = 'BIRD' AND bird_id IS NOT NULL AND cohort_id IS NULL) OR
        (subject_type = 'CHICK_COHORT' AND cohort_id IS NOT NULL AND bird_id IS NULL)
    ),
    UNIQUE (farm_id, subject_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, bird_id) REFERENCES birds(farm_id, bird_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, cohort_id) REFERENCES chick_cohorts(farm_id, cohort_id) ON DELETE RESTRICT
);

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

CREATE TABLE IF NOT EXISTS health_cases (
    case_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    subject_id TEXT NOT NULL,
    title TEXT NOT NULL,
    severity TEXT NOT NULL CHECK (severity IN ('LOW', 'MODERATE', 'HIGH', 'CRITICAL')),
    status TEXT NOT NULL CHECK (status IN ('OPEN', 'MONITORING', 'ISOLATED', 'CLOSED', 'VOIDED')),
    opened_at_utc TEXT NOT NULL,
    closed_at_utc TEXT,
    notes TEXT NOT NULL DEFAULT '',
    UNIQUE (farm_id, case_id),
    FOREIGN KEY (farm_id, subject_id) REFERENCES health_subjects(farm_id, subject_id) ON DELETE RESTRICT
);

-- Unresolved Health reopen policy: CLOSED and VOIDED cases cannot be reopened
CREATE TRIGGER IF NOT EXISTS trg_health_case_no_reopen
BEFORE UPDATE ON health_cases
WHEN OLD.status IN ('CLOSED', 'VOIDED') AND NEW.status != OLD.status
BEGIN
    SELECT RAISE(ABORT, 'Health policy guard: CLOSED and VOIDED cases cannot be reopened');
END;

CREATE TABLE IF NOT EXISTS health_observations (
    observation_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    case_id TEXT NOT NULL,
    observed_at_utc TEXT NOT NULL,
    symptoms TEXT NOT NULL,
    temperature_c REAL,
    observer_person_id TEXT NOT NULL,
    notes TEXT NOT NULL DEFAULT '',
    FOREIGN KEY (farm_id, case_id) REFERENCES health_cases(farm_id, case_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, observer_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS treatment_administrations (
    treatment_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    case_id TEXT NOT NULL,
    medication_name TEXT NOT NULL,
    dosage TEXT NOT NULL,
    administered_at_utc TEXT NOT NULL,
    administered_by_person_id TEXT NOT NULL,
    FOREIGN KEY (farm_id, case_id) REFERENCES health_cases(farm_id, case_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, administered_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS vaccination_programs (
    program_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    name TEXT NOT NULL,
    target_disease TEXT NOT NULL,
    recommended_age_days INTEGER NOT NULL,
    UNIQUE (farm_id, program_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS vaccination_records (
    vaccination_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    program_id TEXT NOT NULL,
    subject_id TEXT NOT NULL,
    administered_at_utc TEXT NOT NULL,
    administered_by_person_id TEXT NOT NULL,
    lot_number TEXT NOT NULL DEFAULT '',
    next_due_at_utc TEXT,
    FOREIGN KEY (farm_id, program_id) REFERENCES vaccination_programs(farm_id, program_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, subject_id) REFERENCES health_subjects(farm_id, subject_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, administered_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

-- ============================================================================
-- 6. INVENTORY & STOCK (C-10 Canonical Ledger & 3-Person Reversal Separation)
-- ============================================================================

CREATE TABLE IF NOT EXISTS inventory_categories (
    category_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    name TEXT NOT NULL,
    UNIQUE (farm_id, name),
    UNIQUE (farm_id, category_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS inventory_items (
    item_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    category_id TEXT NOT NULL,
    sku TEXT NOT NULL,
    name TEXT NOT NULL,
    unit TEXT NOT NULL,
    reorder_threshold REAL NOT NULL DEFAULT 0.0,
    UNIQUE (farm_id, sku),
    UNIQUE (farm_id, item_id),
    FOREIGN KEY (farm_id, category_id) REFERENCES inventory_categories(farm_id, category_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS inventory_lots (
    lot_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    item_id TEXT NOT NULL,
    lot_code TEXT NOT NULL,
    received_at_utc TEXT NOT NULL,
    expiry_date_utc TEXT,
    UNIQUE (farm_id, item_id, lot_code),
    UNIQUE (farm_id, lot_id),
    FOREIGN KEY (farm_id, item_id) REFERENCES inventory_items(farm_id, item_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS inventory_stock_movements (
    movement_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    item_id TEXT NOT NULL,
    lot_id TEXT NOT NULL,
    movement_type TEXT NOT NULL CHECK (movement_type IN ('GOODS_RECEIPT', 'CONSUMPTION', 'FEEDING', 'VACCINATION_USAGE', 'TRANSFER_OUT', 'TRANSFER_IN', 'REVERSAL_INBOUND')),
    quantity_delta REAL NOT NULL,
    occurred_at_utc TEXT NOT NULL,
    actor_person_id TEXT NOT NULL,
    reference_id TEXT NOT NULL DEFAULT '',
    note TEXT NOT NULL DEFAULT '',
    UNIQUE (farm_id, movement_id),
    FOREIGN KEY (farm_id, item_id) REFERENCES inventory_items(farm_id, item_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, lot_id) REFERENCES inventory_lots(farm_id, lot_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, actor_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

CREATE TRIGGER IF NOT EXISTS trg_stock_movements_append_only_update
BEFORE UPDATE ON inventory_stock_movements
BEGIN
    SELECT RAISE(ABORT, 'inventory_stock_movements is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_stock_movements_append_only_delete
BEFORE DELETE ON inventory_stock_movements
BEGIN
    SELECT RAISE(ABORT, 'inventory_stock_movements is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_stock_movements_no_negative_lot_balance
BEFORE INSERT ON inventory_stock_movements
WHEN (
    COALESCE((SELECT SUM(quantity_delta) FROM inventory_stock_movements WHERE farm_id = NEW.farm_id AND lot_id = NEW.lot_id), 0.0)
    + NEW.quantity_delta
) < -0.000001
BEGIN
    SELECT RAISE(ABORT, 'Inventory ledger rule: lot balance cannot drop below zero');
END;

CREATE TABLE IF NOT EXISTS stock_reversal_requests (
    reversal_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    original_movement_id TEXT NOT NULL,
    reversed_quantity REAL NOT NULL CHECK (reversed_quantity > 0.0),
    actor_person_id TEXT NOT NULL,
    approver_person_id TEXT NOT NULL,
    verifier_person_id TEXT NOT NULL,
    inbound_movement_id TEXT NOT NULL,
    reason TEXT NOT NULL,
    created_at_utc TEXT NOT NULL,
    CHECK (actor_person_id != approver_person_id),
    CHECK (actor_person_id != verifier_person_id),
    CHECK (approver_person_id != verifier_person_id),
    UNIQUE (farm_id, original_movement_id),
    UNIQUE (farm_id, inbound_movement_id),
    FOREIGN KEY (farm_id, original_movement_id) REFERENCES inventory_stock_movements(farm_id, movement_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, inbound_movement_id) REFERENCES inventory_stock_movements(farm_id, movement_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, actor_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, approver_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, verifier_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

-- C-10 Trigger: Approver must be active FARM_OWNER or MANAGER; qty <= original usage;
-- paired inbound movement must be REVERSAL_INBOUND for same item/lot with exact reversed_quantity.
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

CREATE TRIGGER IF NOT EXISTS trg_c10_reversal_append_only_update
BEFORE UPDATE ON stock_reversal_requests
BEGIN
    SELECT RAISE(ABORT, 'stock_reversal_requests is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_c10_reversal_append_only_delete
BEFORE DELETE ON stock_reversal_requests
BEGIN
    SELECT RAISE(ABORT, 'stock_reversal_requests is append-only');
END;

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

CREATE TABLE IF NOT EXISTS feed_formulations (
    formulation_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    name TEXT NOT NULL,
    target_stage TEXT NOT NULL,
    ingredients_summary TEXT NOT NULL,
    UNIQUE (farm_id, name),
    UNIQUE (farm_id, formulation_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS feeding_records (
    feeding_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    formulation_id TEXT NOT NULL,
    lot_id TEXT NOT NULL,
    quantity_fed REAL NOT NULL CHECK (quantity_fed > 0.0),
    fed_at_utc TEXT NOT NULL,
    fed_by_person_id TEXT NOT NULL,
    FOREIGN KEY (farm_id, formulation_id) REFERENCES feed_formulations(farm_id, formulation_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, lot_id) REFERENCES inventory_lots(farm_id, lot_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, fed_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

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

-- ============================================================================
-- 7. FARM ASSETS & EQUIPMENT (Maintenance Nested Inside Assets)
-- ============================================================================

CREATE TABLE IF NOT EXISTS farm_assets (
    asset_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    asset_tag TEXT NOT NULL,
    name TEXT NOT NULL,
    category TEXT NOT NULL,
    serial_number TEXT NOT NULL DEFAULT '',
    acquired_at_utc TEXT NOT NULL,
    current_status TEXT NOT NULL CHECK (current_status IN ('ACTIVE', 'UNDER_REPAIR', 'RETIRED', 'DISPOSED', 'LOST')),
    notes TEXT NOT NULL DEFAULT '',
    UNIQUE (farm_id, asset_tag),
    UNIQUE (farm_id, asset_id),
    FOREIGN KEY (farm_id) REFERENCES farms(farm_id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS asset_status_events (
    event_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    asset_id TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'UNDER_REPAIR', 'RETIRED', 'DISPOSED', 'LOST')),
    changed_at_utc TEXT NOT NULL,
    changed_by_person_id TEXT NOT NULL,
    note TEXT NOT NULL,
    FOREIGN KEY (farm_id, asset_id) REFERENCES farm_assets(farm_id, asset_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, changed_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

CREATE TRIGGER IF NOT EXISTS trg_asset_status_events_append_only_update
BEFORE UPDATE ON asset_status_events
BEGIN
    SELECT RAISE(ABORT, 'asset_status_events is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_asset_status_events_append_only_delete
BEFORE DELETE ON asset_status_events
BEGIN
    SELECT RAISE(ABORT, 'asset_status_events is append-only');
END;

CREATE TABLE IF NOT EXISTS asset_maintenance_records (
    maintenance_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    asset_id TEXT NOT NULL,
    record_type TEXT NOT NULL CHECK (record_type IN ('ROUTINE_MAINTENANCE', 'REPAIR', 'CALIBRATION')),
    performed_at_utc TEXT NOT NULL,
    performed_by_person_id TEXT NOT NULL,
    summary TEXT NOT NULL,
    FOREIGN KEY (farm_id, asset_id) REFERENCES farm_assets(farm_id, asset_id) ON DELETE RESTRICT,
    FOREIGN KEY (farm_id, performed_by_person_id) REFERENCES farm_person_links(farm_id, person_id) ON DELETE RESTRICT
);

-- ============================================================================
-- 8. C-11 FINANCE BOUNDARY (OPERATIONALLY DISABLED)
-- ============================================================================

CREATE TABLE IF NOT EXISTS finance_operational_ledger (
    tx_id TEXT PRIMARY KEY NOT NULL,
    farm_id TEXT NOT NULL,
    tx_type TEXT NOT NULL,
    amount_minor INTEGER NOT NULL,
    currency TEXT NOT NULL,
    posted_at_utc TEXT NOT NULL
);

CREATE TRIGGER IF NOT EXISTS trg_c11_finance_disabled_insert
BEFORE INSERT ON finance_operational_ledger
BEGIN
    SELECT RAISE(ABORT, 'C-11 BLOCKED: Operational finance is disabled pending approval');
END;

