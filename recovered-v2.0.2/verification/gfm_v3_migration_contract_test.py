#!/usr/bin/env python3
"""Executable SQLite contract tests for the GFM v3 2->3 hardening overlay."""
import sqlite3
import unittest

BASE = """
PRAGMA foreign_keys=ON;
CREATE TABLE farms(farm_id TEXT PRIMARY KEY, name TEXT NOT NULL, created_at_utc TEXT NOT NULL);
CREATE TABLE persons(person_id TEXT PRIMARY KEY, full_name TEXT NOT NULL);
CREATE TABLE farm_person_links(
 farm_id TEXT NOT NULL, person_id TEXT NOT NULL, role TEXT NOT NULL, is_active INTEGER NOT NULL,
 assigned_at_utc TEXT NOT NULL, PRIMARY KEY(farm_id,person_id),
 FOREIGN KEY(farm_id) REFERENCES farms(farm_id), FOREIGN KEY(person_id) REFERENCES persons(person_id));
CREATE TABLE birds(
 bird_id TEXT PRIMARY KEY, farm_id TEXT NOT NULL, wing_band TEXT NOT NULL, call_name TEXT NOT NULL,
 sex TEXT NOT NULL, created_at_utc TEXT NOT NULL, UNIQUE(farm_id,bird_id),
 FOREIGN KEY(farm_id) REFERENCES farms(farm_id));
CREATE TABLE bird_status_events(
 event_id TEXT PRIMARY KEY, farm_id TEXT NOT NULL, bird_id TEXT NOT NULL, status TEXT NOT NULL,
 effective_at_utc TEXT NOT NULL, recorded_by_person_id TEXT NOT NULL, reason TEXT NOT NULL,
 is_correction_successor INTEGER NOT NULL DEFAULT 0, supersedes_event_id TEXT,
 UNIQUE(farm_id,bird_id,event_id),
 FOREIGN KEY(farm_id,bird_id) REFERENCES birds(farm_id,bird_id),
 FOREIGN KEY(farm_id,recorded_by_person_id) REFERENCES farm_person_links(farm_id,person_id),
 FOREIGN KEY(farm_id,bird_id,supersedes_event_id) REFERENCES bird_status_events(farm_id,bird_id,event_id));
CREATE TABLE bird_correction_cases(
 case_id TEXT PRIMARY KEY, farm_id TEXT NOT NULL, bird_id TEXT NOT NULL, source_event_id TEXT NOT NULL,
 proposed_status TEXT NOT NULL, reason TEXT NOT NULL, requested_by_person_id TEXT NOT NULL,
 requested_at_utc TEXT NOT NULL, case_state TEXT NOT NULL, reviewed_by_person_id TEXT,
 reviewed_at_utc TEXT, review_note TEXT, reserved_successor_event_id TEXT NOT NULL UNIQUE,
 FOREIGN KEY(farm_id,bird_id,source_event_id) REFERENCES bird_status_events(farm_id,bird_id,event_id),
 FOREIGN KEY(farm_id,requested_by_person_id) REFERENCES farm_person_links(farm_id,person_id),
 FOREIGN KEY(farm_id,reviewed_by_person_id) REFERENCES farm_person_links(farm_id,person_id));
CREATE TRIGGER trg_c07_successor_event_must_match_approved_case
BEFORE INSERT ON bird_status_events WHEN NEW.is_correction_successor=1 AND NOT EXISTS(
 SELECT 1 FROM bird_correction_cases c WHERE c.reserved_successor_event_id=NEW.event_id
 AND c.farm_id=NEW.farm_id AND c.bird_id=NEW.bird_id AND c.case_state='APPROVED')
BEGIN SELECT RAISE(ABORT,'C-07 successor requires approved case'); END;
CREATE TRIGGER trg_bird_status_events_append_only_update BEFORE UPDATE ON bird_status_events
BEGIN SELECT RAISE(ABORT,'append-only'); END;
CREATE TABLE inventory_stock_movements(
 movement_id TEXT PRIMARY KEY, farm_id TEXT NOT NULL, item_id TEXT NOT NULL, lot_id TEXT NOT NULL,
 movement_type TEXT NOT NULL, quantity_delta REAL NOT NULL, occurred_at_utc TEXT NOT NULL,
 actor_person_id TEXT NOT NULL, reference_id TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '');
CREATE TABLE stock_reversal_requests(
 reversal_id TEXT PRIMARY KEY, farm_id TEXT NOT NULL, original_movement_id TEXT NOT NULL,
 reversed_quantity REAL NOT NULL, actor_person_id TEXT NOT NULL, approver_person_id TEXT NOT NULL,
 verifier_person_id TEXT NOT NULL, inbound_movement_id TEXT NOT NULL, reason TEXT NOT NULL,
 created_at_utc TEXT NOT NULL);
"""

OVERLAY = """
CREATE TRIGGER trg_c07_create_successor_after_approval
AFTER UPDATE OF case_state ON bird_correction_cases
WHEN NEW.case_state='APPROVED' AND OLD.case_state!='APPROVED'
BEGIN
 INSERT INTO bird_status_events(event_id,farm_id,bird_id,status,effective_at_utc,
 recorded_by_person_id,reason,is_correction_successor,supersedes_event_id)
 VALUES(NEW.reserved_successor_event_id,NEW.farm_id,NEW.bird_id,NEW.proposed_status,
 COALESCE(NEW.reviewed_at_utc,NEW.requested_at_utc),NEW.reviewed_by_person_id,
 NEW.reason,1,NEW.source_event_id);
END;
CREATE TRIGGER trg_c10_v3_reversal_fail_closed BEFORE INSERT ON stock_reversal_requests
BEGIN SELECT RAISE(ABORT,'C-10 disabled in v3'); END;
CREATE TRIGGER trg_c10_v3_inbound_fail_closed BEFORE INSERT ON inventory_stock_movements
WHEN NEW.movement_type='REVERSAL_INBOUND'
BEGIN SELECT RAISE(ABORT,'C-10 disabled in v3'); END;
"""

class MigrationContractTests(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.db.execute("PRAGMA foreign_keys=ON")
        self.db.executescript(BASE)
        self.db.execute("INSERT INTO farms VALUES('f','Farm','2026-01-01')")
        for pid, role in [('requester','HANDLER'),('reviewer','FARM_OWNER')]:
            self.db.execute("INSERT INTO persons VALUES(?,?)",(pid,pid))
            self.db.execute("INSERT INTO farm_person_links VALUES('f',?,?,1,'2026-01-01')",(pid,role))
        self.db.execute("INSERT INTO birds VALUES('b','f','WB1','Bird','MALE','2026-01-01')")
        self.db.execute("""INSERT INTO bird_status_events VALUES
          ('src','f','b','ACTIVE','2026-01-01','requester','original',0,NULL)""")
        self.db.execute("""INSERT INTO bird_correction_cases VALUES
          ('case','f','b','src','DECEASED','original request reason','requester',
           '2026-01-02','OPEN',NULL,NULL,NULL,'succ')""")
        self.db.executescript(OVERLAY)

    def tearDown(self):
        self.db.close()

    def test_approval_creates_exactly_one_successor_preserving_request_reason(self):
        self.db.execute("""UPDATE bird_correction_cases SET case_state='APPROVED',
          reviewed_by_person_id='reviewer', reviewed_at_utc='2026-01-03',
          review_note='reviewed' WHERE case_id='case'""")
        rows = self.db.execute("""SELECT event_id,status,effective_at_utc,recorded_by_person_id,
          reason,is_correction_successor,supersedes_event_id FROM bird_status_events
          WHERE event_id='succ'""").fetchall()
        self.assertEqual(rows,[('succ','DECEASED','2026-01-03','reviewer',
                                'original request reason',1,'src')])
        self.assertEqual(self.db.execute("SELECT COUNT(*) FROM bird_status_events WHERE event_id='succ'").fetchone()[0],1)

    def test_rejected_case_does_not_create_successor(self):
        self.db.execute("""UPDATE bird_correction_cases SET case_state='REJECTED',
          reviewed_by_person_id='reviewer', reviewed_at_utc='2026-01-03' WHERE case_id='case'""")
        self.assertEqual(self.db.execute("SELECT COUNT(*) FROM bird_status_events WHERE event_id='succ'").fetchone()[0],0)

    def test_c07_successor_cannot_be_inserted_before_approval(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("""INSERT INTO bird_status_events VALUES
              ('succ','f','b','DECEASED','2026-01-03','reviewer','x',1,'src')""")

    def test_c10_reversal_request_is_fail_closed(self):
        with self.assertRaisesRegex(sqlite3.IntegrityError,'C-10 disabled'):
            self.db.execute("""INSERT INTO stock_reversal_requests VALUES
              ('r','f','m',1,'requester','reviewer','third','inb','reason','2026-01-03')""")

    def test_c10_reversal_inbound_is_fail_closed(self):
        with self.assertRaisesRegex(sqlite3.IntegrityError,'C-10 disabled'):
            self.db.execute("""INSERT INTO inventory_stock_movements VALUES
              ('inb','f','item','lot','REVERSAL_INBOUND',1,'2026-01-03','requester','m','')""")

    def test_existing_source_status_event_remains_immutable(self):
        with self.assertRaisesRegex(sqlite3.IntegrityError,'append-only'):
            self.db.execute("UPDATE bird_status_events SET reason='rewritten' WHERE event_id='src'")

if __name__ == '__main__':
    unittest.main(verbosity=2)
