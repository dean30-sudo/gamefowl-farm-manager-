-- GFM v3 migration overlay: Room schema version 2 -> 3
-- Apply inside the Room migration transaction after the C-07 preflight query.
-- Existing audit and reversal rows are retained; no historical rows are rewritten.

-- Preflight must reject conflicting existing successors before this statement.
-- Only approved cases with no reserved event are backfilled; historical rows are never rewritten.
INSERT INTO bird_status_events (
    event_id, farm_id, bird_id, status, effective_at_utc,
    recorded_by_person_id, reason, is_correction_successor, supersedes_event_id
)
SELECT
    c.reserved_successor_event_id, c.farm_id, c.bird_id, c.proposed_status,
    c.reviewed_at_utc, c.reviewed_by_person_id, c.reason, 1, c.source_event_id
FROM bird_correction_cases c
LEFT JOIN bird_status_events e ON e.event_id = c.reserved_successor_event_id
WHERE c.case_state = 'APPROVED' AND e.event_id IS NULL;

DROP TRIGGER IF EXISTS trg_c07_create_successor_after_approval;
CREATE TRIGGER trg_c07_create_successor_after_approval
AFTER UPDATE OF case_state ON bird_correction_cases
WHEN NEW.case_state = 'APPROVED' AND OLD.case_state != 'APPROVED'
BEGIN
    INSERT INTO bird_status_events (
        event_id, farm_id, bird_id, status, effective_at_utc,
        recorded_by_person_id, reason, is_correction_successor, supersedes_event_id
    )
    VALUES (
        NEW.reserved_successor_event_id, NEW.farm_id, NEW.bird_id,
        NEW.proposed_status, COALESCE(NEW.reviewed_at_utc, NEW.requested_at_utc),
        NEW.reviewed_by_person_id, NEW.reason, 1, NEW.source_event_id
    );
END;

DROP TRIGGER IF EXISTS trg_c10_reversal_validation;
DROP TRIGGER IF EXISTS trg_c10_reversal_inbound_disabled;
DROP TRIGGER IF EXISTS trg_c10_v3_reversal_fail_closed;
DROP TRIGGER IF EXISTS trg_c10_v3_inbound_fail_closed;
CREATE TRIGGER trg_c10_v3_reversal_fail_closed
BEFORE INSERT ON stock_reversal_requests
BEGIN
    SELECT RAISE(ABORT,
      'C-10 disabled in v3: independent human physical verification is not enforceable in offline mode');
END;

CREATE TRIGGER trg_c10_v3_inbound_fail_closed
BEFORE INSERT ON inventory_stock_movements
WHEN NEW.movement_type = 'REVERSAL_INBOUND'
BEGIN
    SELECT RAISE(ABORT,
      'C-10 disabled in v3: reversal inbound movements require an independently verifiable approval workflow');
END;
