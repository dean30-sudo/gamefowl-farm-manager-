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
-- v3 canonical integer stock ledger. Legacy REAL tables remain untouched.
CREATE TABLE IF NOT EXISTS v3_inventory_items (
  item_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, name TEXT NOT NULL,
  category_code TEXT NOT NULL, base_unit_code TEXT NOT NULL, unit_scale INTEGER NOT NULL,
  is_active INTEGER NOT NULL,
  FOREIGN KEY(farm_id) REFERENCES farms(farm_id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_items_farm_id_item_id ON v3_inventory_items(farm_id,item_id);
CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_items_farm_id_name ON v3_inventory_items(farm_id,name);
CREATE TABLE IF NOT EXISTS v3_inventory_lots (
  lot_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, item_id TEXT NOT NULL,
  lot_code TEXT NOT NULL, expiry_date TEXT, quality_state TEXT NOT NULL,
  FOREIGN KEY(farm_id,item_id) REFERENCES v3_inventory_items(farm_id,item_id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_lot_id ON v3_inventory_lots(farm_id,lot_id);
CREATE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_item_id ON v3_inventory_lots(farm_id,item_id);
CREATE UNIQUE INDEX IF NOT EXISTS index_v3_inventory_lots_farm_id_item_id_lot_code ON v3_inventory_lots(farm_id,item_id,lot_code);
CREATE TABLE IF NOT EXISTS v3_stock_movements (
  movement_id TEXT NOT NULL PRIMARY KEY, farm_id TEXT NOT NULL, item_id TEXT NOT NULL,
  lot_id TEXT, movement_type TEXT NOT NULL, quantity_delta_base_units INTEGER NOT NULL,
  occurred_at_utc TEXT NOT NULL, recorded_by_person_id TEXT NOT NULL,
  source_type TEXT NOT NULL, source_id TEXT NOT NULL, idempotency_key TEXT NOT NULL,
  payload_hash TEXT NOT NULL,
  FOREIGN KEY(farm_id,item_id) REFERENCES v3_inventory_items(farm_id,item_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY(farm_id,lot_id) REFERENCES v3_inventory_lots(farm_id,lot_id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY(farm_id,recorded_by_person_id) REFERENCES farm_person_links(farm_id,person_id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE TRIGGER IF NOT EXISTS trg_v3_stock_active_item_guard
BEFORE INSERT ON v3_stock_movements
WHEN NOT EXISTS (
  SELECT 1 FROM v3_inventory_items i
  WHERE i.farm_id=NEW.farm_id AND i.item_id=NEW.item_id AND i.is_active=1
)
BEGIN SELECT RAISE(ABORT,'Inactive inventory item cannot receive stock movements'); END;
CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_movement_id ON v3_stock_movements(farm_id,movement_id);
CREATE UNIQUE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_idempotency_key ON v3_stock_movements(farm_id,idempotency_key);
CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_item_id_occurred_at_utc ON v3_stock_movements(farm_id,item_id,occurred_at_utc);
CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_lot_id ON v3_stock_movements(farm_id,lot_id);
CREATE INDEX IF NOT EXISTS index_v3_stock_movements_farm_id_recorded_by_person_id ON v3_stock_movements(farm_id,recorded_by_person_id);
