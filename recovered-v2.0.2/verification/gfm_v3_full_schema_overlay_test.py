from pathlib import Path
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[1]
V2_SCHEMA = (ROOT / "app/src/main/assets/gfm_schema_v2.sql").read_text(encoding="utf-8")
OVERLAY = (ROOT / "app/src/main/assets/gfm_schema_v3_migration_2_3.sql").read_text(encoding="utf-8")

PREFLIGHT = """
SELECT COUNT(*)
FROM bird_correction_cases c
LEFT JOIN bird_status_events e ON e.event_id = c.reserved_successor_event_id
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
      WHERE other.farm_id = c.farm_id AND other.bird_id = c.bird_id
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
"""


def new_v2_database():
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    db.executescript(V2_SCHEMA)
    db.execute("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','t0')")
    for person, role in (("requester", "HANDLER"), ("owner", "FARM_OWNER")):
        db.execute(
            "INSERT INTO persons(person_id,full_name,contact_note,is_active,created_at_utc) VALUES(?,?, '',1,'t0')",
            (person, person),
        )
        db.execute(
            "INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f',?,?,1,'t0')",
            (person, role),
        )
    db.execute(
        "INSERT INTO birds(bird_id,farm_id,wing_band,call_name,sex,created_at_utc) VALUES('b','f','WB1','Bird','MALE','t0')"
    )
    db.execute(
        """INSERT INTO bird_status_events(
            event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason,
            is_correction_successor,supersedes_event_id
        ) VALUES('src','f','b','ACTIVE','t0','requester','initial',0,NULL)"""
    )
    return db


def add_case(db, case_id, proposed, reason, reserved_id):
    db.execute(
        """INSERT INTO bird_correction_cases(
            case_id,farm_id,bird_id,source_event_id,proposed_status,reason,
            requested_by_person_id,requested_at_utc,case_state,reserved_successor_event_id
        ) VALUES(?, 'f','b','src',?,?, 'requester','t1','OPEN',?)""",
        (case_id, proposed, reason, reserved_id),
    )


def approve_v2_case(db, case_id, reserved_id, reviewed_at="t2", event_effective_at=None, with_successor=True):
    db.execute(
        """UPDATE bird_correction_cases SET case_state='APPROVED',
            reviewed_by_person_id='owner',reviewed_at_utc=?,review_note='legacy note'
            WHERE case_id=?""",
        (reviewed_at, case_id),
    )
    if with_successor:
        db.execute(
            """INSERT INTO bird_status_events(
                event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,
                reason,is_correction_successor,supersedes_event_id
            ) VALUES(?, 'f','b',(SELECT proposed_status FROM bird_correction_cases WHERE case_id=?),
                ?, 'owner', ?,1,'src')""",
            (reserved_id, case_id, event_effective_at or reviewed_at, f"Approved correction case {case_id}: legacy note"),
        )


class FullV2ToV3OverlayTests(unittest.TestCase):
    def test_valid_historical_v2_successor_passes_preflight(self):
        db = new_v2_database()
        try:
            add_case(db, "approved", "DECEASED", "original request", "succ")
            approve_v2_case(db, "approved", "succ")
            self.assertEqual(db.execute(PREFLIGHT).fetchone()[0], 0)
        finally:
            db.close()

    def test_valid_missing_historical_successor_is_backfilled(self):
        db = new_v2_database()
        try:
            add_case(db, "approved", "DECEASED", "original request", "succ")
            approve_v2_case(db, "approved", "succ", with_successor=False)
            self.assertEqual(db.execute(PREFLIGHT).fetchone()[0], 0)
            db.executescript(OVERLAY)
            row = db.execute("""SELECT status,effective_at_utc,recorded_by_person_id,
                reason,is_correction_successor,supersedes_event_id
                FROM bird_status_events WHERE event_id='succ'""").fetchone()
            self.assertEqual(row, ("DECEASED","t2","owner","original request",1,"src"))
        finally:
            db.close()

    def test_mismatched_historical_successor_fails_preflight(self):
        db = new_v2_database()
        try:
            add_case(db, "approved", "DECEASED", "original request", "succ")
            approve_v2_case(db, "approved", "succ", event_effective_at="wrong-time")
            self.assertEqual(db.execute(PREFLIGHT).fetchone()[0], 1)
        finally:
            db.close()

    def test_full_schema_overlay_creates_one_database_owned_successor(self):
        db = new_v2_database()
        try:
            add_case(db, "new-case", "SOLD", "original request reason", "new-succ")
            db.execute("CREATE TRIGGER sentinel_unrelated_trigger BEFORE INSERT ON farms BEGIN SELECT RAISE(ABORT,'sentinel'); END")
            db.executescript(OVERLAY)
            db.execute(
                """UPDATE bird_correction_cases SET case_state='APPROVED',
                    reviewed_by_person_id='owner',reviewed_at_utc='t2',review_note='review note'
                    WHERE case_id='new-case'"""
            )
            row = db.execute(
                """SELECT status,effective_at_utc,recorded_by_person_id,reason,
                    is_correction_successor,supersedes_event_id
                    FROM bird_status_events WHERE event_id='new-succ'"""
            ).fetchone()
            self.assertEqual(row, ("SOLD","t2","owner","original request reason",1,"src"))
            self.assertEqual(db.execute("SELECT COUNT(*) FROM bird_status_events WHERE event_id='new-succ'").fetchone()[0], 1)
            self.assertEqual(db.execute("PRAGMA foreign_key_check").fetchall(), [])
            names = {row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='trigger'")}
            self.assertIn("sentinel_unrelated_trigger", names)
            self.assertIn("trg_c07_create_successor_after_approval", names)
            self.assertNotIn("trg_c10_reversal_validation", names)
            self.assertNotIn("trg_c10_reversal_inbound_disabled", names)
        finally:
            db.close()


    def test_successor_trigger_failure_rolls_back_approval_in_full_schema(self):
        db = new_v2_database()
        try:
            add_case(db, "new-case", "SOLD", "original reason", "succ")
            db.executescript(OVERLAY)
            db.execute("DROP TRIGGER trg_c07_ordinary_event_cannot_use_reserved_id")
            db.execute("""INSERT INTO bird_status_events(
                event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,
                reason,is_correction_successor,supersedes_event_id
            ) VALUES('succ','f','b','ACTIVE','t2','owner','conflicting event',0,NULL)""")
            with self.assertRaises(sqlite3.IntegrityError):
                db.execute("""UPDATE bird_correction_cases SET case_state='APPROVED',
                    reviewed_by_person_id='owner',reviewed_at_utc='t2',review_note='note'
                    WHERE case_id='new-case'""")
            state = db.execute("SELECT case_state FROM bird_correction_cases WHERE case_id='new-case'").fetchone()[0]
            self.assertEqual(state, "OPEN")
            self.assertEqual(db.execute("SELECT COUNT(*) FROM bird_status_events WHERE event_id='succ'").fetchone()[0], 1)
        finally:
            db.close()

    def test_full_schema_overlay_blocks_both_c10_write_paths_and_is_idempotent(self):
        db = new_v2_database()
        try:
            db.executescript(OVERLAY)
            db.executescript(OVERLAY)
            with self.assertRaisesRegex(sqlite3.IntegrityError, "C-10 disabled in v3"):
                db.execute(
                    """INSERT INTO stock_reversal_requests(
                        reversal_id,farm_id,original_movement_id,reversed_quantity,actor_person_id,
                        approver_person_id,verifier_person_id,inbound_movement_id,reason,created_at_utc
                    ) VALUES('r','f','missing',1,'requester','owner','third','inbound','reason','t3')"""
                )
            with self.assertRaisesRegex(sqlite3.IntegrityError, "C-10 disabled in v3"):
                db.execute(
                    """INSERT INTO inventory_stock_movements(
                        movement_id,farm_id,item_id,lot_id,movement_type,quantity_delta,
                        occurred_at_utc,actor_person_id,reference_id,note
                    ) VALUES('in','f','missing-item','missing-lot','REVERSAL_INBOUND',1,'t3','requester','r','')"""
                )
        finally:
            db.close()


if __name__ == "__main__":
    unittest.main(verbosity=2)
