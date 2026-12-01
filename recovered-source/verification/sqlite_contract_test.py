"""SQLite-only contract checks; these do not replace Room/JVM/device tests."""
import pathlib
import sqlite3
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
V2 = (ROOT / 'app/src/main/assets/gfm_schema_v2.sql').read_text()
V1 = (ROOT / 'verification/fixtures/gfm_schema_v1.sql').read_text()


def migration_preflight_v1(db):
    """Mirror only the fail-closed data checks in Room MIGRATION_1_2."""
    has_egg_table = db.execute(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name='egg_records'"
    ).fetchone() is not None
    if has_egg_table and db.execute('SELECT COUNT(*) FROM egg_records').fetchone()[0] > 0:
        raise RuntimeError('legacy individual egg records require manual reconciliation')
    invalid_movements = db.execute(
        "SELECT COUNT(*) FROM inventory_stock_movements "
        "WHERE movement_type IN ('FEEDING','TRANSFER_IN','TRANSFER_OUT')"
    ).fetchone()[0]
    if invalid_movements > 0:
        raise RuntimeError('legacy feeding/transfer movements require manual review')


class SchemaContractTests(unittest.TestCase):
    def db_v2(self):
        db = sqlite3.connect(':memory:')
        db.execute('PRAGMA foreign_keys=ON')
        db.executescript(V2)
        return db

    def seed_c07(self, db):
        db.execute("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','now')")
        for person_id, role in [
            ('owner', 'FARM_OWNER'),
            ('manager', 'MANAGER'),
            ('requester', 'HANDLER'),
            ('witness', 'VET_TECH'),
            ('observer', 'OBSERVER'),
        ]:
            db.execute(
                "INSERT INTO persons(person_id,full_name,created_at_utc) VALUES(?,?, 'now')",
                (person_id, person_id),
            )
            db.execute(
                "INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f',?,?,1,'now')",
                (person_id, role),
            )
        db.execute(
            "INSERT INTO birds(bird_id,farm_id,wing_band,call_name,sex,created_at_utc) "
            "VALUES('b','f','W1','Bird One','UNKNOWN','now')"
        )
        db.execute(
            "INSERT INTO bird_status_events(event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason) "
            "VALUES('source','f','b','ACTIVE','now','requester','initial')"
        )

    def insert_correction_case(self, db, case_id='case1', status='SOLD', requester='requester', reserved='successor1'):
        db.execute(
            "INSERT INTO bird_correction_cases(case_id,farm_id,bird_id,source_event_id,proposed_status,reason,"
            "requested_by_person_id,requested_at_utc,case_state,reserved_successor_event_id) "
            "VALUES(?,?,?,?,?,?,?,'now','OPEN',?)",
            (case_id, 'f', 'b', 'source', status, 'correct source record', requester, reserved),
        )

    def seed_c10(self, db):
        db.execute("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','now')")
        for person_id, role in [
            ('owner', 'FARM_OWNER'),
            ('manager', 'MANAGER'),
            ('handler', 'HANDLER'),
            ('witness', 'VET_TECH'),
        ]:
            db.execute(
                "INSERT INTO persons(person_id,full_name,created_at_utc) VALUES(?,?, 'now')",
                (person_id, person_id),
            )
            db.execute(
                "INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f',?,?,1,'now')",
                (person_id, role),
            )
        db.execute("INSERT INTO inventory_categories(category_id,farm_id,name) VALUES('cat','f','Health')")
        db.execute(
            "INSERT INTO inventory_items(item_id,farm_id,category_id,sku,name,unit) "
            "VALUES('item','f','cat','SKU1','Medicine','ml')"
        )
        db.execute(
            "INSERT INTO inventory_lots(lot_id,farm_id,item_id,lot_code,received_at_utc) "
            "VALUES('lot','f','item','LOT1','now')"
        )
        self.insert_movement(db, 'receipt', 'GOODS_RECEIPT', 20.0, 'owner')
        self.insert_movement(db, 'usage1', 'VACCINATION_USAGE', -4.0, 'handler')
        self.insert_movement(db, 'usage2', 'VACCINATION_USAGE', -4.0, 'handler')
        self.insert_movement(db, 'inbound1', 'REVERSAL_INBOUND', 4.0, 'handler')
        self.insert_movement(db, 'inbound2', 'REVERSAL_INBOUND', 4.1, 'handler')

    @staticmethod
    def insert_movement(db, movement_id, movement_type, quantity, actor):
        db.execute(
            "INSERT INTO inventory_stock_movements(movement_id,farm_id,item_id,lot_id,movement_type,quantity_delta,"
            "occurred_at_utc,actor_person_id,reference_id,note) VALUES(?, 'f','item','lot', ?, ?, 'now', ?, '', '')",
            (movement_id, movement_type, quantity, actor),
        )

    def test_fresh_schema_integrity_and_scope(self):
        db = self.db_v2()
        self.assertEqual(db.execute('PRAGMA integrity_check').fetchone()[0], 'ok')
        self.assertEqual(db.execute('PRAGMA foreign_key_check').fetchall(), [])
        names = {r[0].lower() for r in db.execute("SELECT name FROM sqlite_master WHERE type IN ('table','view','trigger')")}
        self.assertNotIn('egg_records', names)
        self.assertFalse(any('asset' in n or 'finance' in n for n in names))
        self.assertIn('incubation_assignments', names)
        self.assertIn('hatch_outcomes', names)

    def test_aggregate_assignment_and_outcome_exact_capacity_boundaries(self):
        db = self.db_v2()
        db.execute("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','now')")
        db.execute("INSERT INTO incubation_cycles(cycle_id,farm_id,incubator_name,started_at_utc,expected_hatch_utc,status) VALUES('c','f','I','now','later','ACTIVE')")
        db.execute("INSERT INTO egg_collection_lots(lot_id,farm_id,pairing_id,collected_date_utc,egg_count,storage_location,notes) VALUES('l','f',NULL,'today',5,'','')")
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute("INSERT INTO incubation_assignments VALUES('zero','f','c','l',0,'now')")
        db.execute("INSERT INTO incubation_assignments VALUES('a1','f','c','l',5,'now')")
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute("INSERT INTO incubation_assignments VALUES('a2','f','c','l',1,'now')")
        db.execute("INSERT INTO hatch_outcomes VALUES('o1','f','a1',2,1,1,1,'now','exact capacity')")
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute("INSERT INTO hatch_outcomes VALUES('o2','f','a1',0,0,0,1,'now','over capacity')")
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute("INSERT INTO hatch_outcomes VALUES('negative','f','a1',-1,0,0,0,'now','negative')")
        self.assertEqual(
            db.execute("SELECT SUM(hatched_count+failed_count+infertile_count+unknown_count) FROM hatch_outcomes WHERE assignment_id='a1'").fetchone()[0],
            5,
        )

    def test_c07_reserved_successor_self_review_and_resolved_immutability(self):
        db = self.db_v2()
        self.seed_c07(db)
        self.insert_correction_case(db)
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute(
                "INSERT INTO bird_status_events(event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason) "
                "VALUES('successor1','f','b','SOLD','later','requester','ordinary event cannot consume reservation')"
            )
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute(
                "UPDATE bird_correction_cases SET case_state='APPROVED',reviewed_by_person_id='requester',reviewed_at_utc='now' WHERE case_id='case1'"
            )
        db.execute(
            "UPDATE bird_correction_cases SET case_state='APPROVED',reviewed_by_person_id='manager',reviewed_at_utc='now',review_note='reviewed' WHERE case_id='case1'"
        )
        db.execute(
            "INSERT INTO bird_status_events(event_id,farm_id,bird_id,status,effective_at_utc,recorded_by_person_id,reason,is_correction_successor,supersedes_event_id) "
            "VALUES('successor1','f','b','SOLD','later','manager','approved correction',1,'source')"
        )
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute("UPDATE bird_correction_cases SET case_state='REJECTED' WHERE case_id='case1'")
        self.assertEqual(db.execute("SELECT COUNT(*) FROM bird_status_events WHERE event_id='successor1'").fetchone()[0], 1)

    def test_c07_deceased_correction_requires_active_owner_review(self):
        db = self.db_v2()
        self.seed_c07(db)
        self.insert_correction_case(db, case_id='case-deceased', status='DECEASED', reserved='successor-deceased')
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute(
                "UPDATE bird_correction_cases SET case_state='APPROVED',reviewed_by_person_id='manager',reviewed_at_utc='now' WHERE case_id='case-deceased'"
            )
        db.execute(
            "UPDATE bird_correction_cases SET case_state='APPROVED',reviewed_by_person_id='owner',reviewed_at_utc='now' WHERE case_id='case-deceased'"
        )
        self.assertEqual(db.execute("SELECT case_state FROM bird_correction_cases WHERE case_id='case-deceased'").fetchone()[0], 'APPROVED')

    def test_c10_reversal_quantity_roles_and_three_person_boundary(self):
        db = self.db_v2()
        self.seed_c10(db)
        # Exact equality to the original eligible usage is permitted.
        db.execute(
            "INSERT INTO stock_reversal_requests VALUES('r1','f','usage1',4.0,'handler','owner','manager','inbound1','exact cap','now')"
        )
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute("UPDATE stock_reversal_requests SET reason='edit' WHERE reversal_id='r1'")
        # A quantity above the original outbound usage is rejected even with a matching inbound row.
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute(
                "INSERT INTO stock_reversal_requests VALUES('r2','f','usage2',4.1,'handler','owner','manager','inbound2','over cap','now')"
            )
        # A non-manager/non-owner cannot approve, although all three people are distinct and active.
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute(
                "INSERT INTO stock_reversal_requests VALUES('r3','f','usage2',4.0,'handler','witness','manager','inbound1','wrong role','now')"
            )
        # Actor and approver must be distinct (also covered by the table CHECK constraint).
        with self.assertRaises(sqlite3.IntegrityError):
            db.execute(
                "INSERT INTO stock_reversal_requests VALUES('r4','f','usage2',4.0,'handler','handler','manager','inbound1','same person','now')"
            )
        self.assertEqual(db.execute("SELECT COUNT(*) FROM stock_reversal_requests").fetchone()[0], 1)

    def test_legacy_per_egg_migration_guard_is_non_destructive(self):
        db = sqlite3.connect(':memory:')
        db.execute('PRAGMA foreign_keys=ON')
        db.executescript(V1)
        db.execute("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','now')")
        db.execute("INSERT INTO egg_collection_lots(lot_id,farm_id,collected_date_utc,egg_count) VALUES('l','f','today',1)")
        db.execute("INSERT INTO egg_records(egg_id,farm_id,lot_id,egg_code,status) VALUES('e','f','l','E1','STORED')")
        db.commit()
        db.execute('BEGIN')
        with self.assertRaisesRegex(RuntimeError, 'individual egg'):
            migration_preflight_v1(db)
        db.rollback()
        self.assertEqual(db.execute('SELECT COUNT(*) FROM egg_records').fetchone()[0], 1)
        self.assertEqual(db.execute('SELECT COUNT(*) FROM egg_collection_lots').fetchone()[0], 1)

    def test_legacy_feeding_and_transfer_migration_guard_is_non_destructive(self):
        db = sqlite3.connect(':memory:')
        db.execute('PRAGMA foreign_keys=ON')
        db.executescript(V1)
        db.execute("INSERT INTO farms(farm_id,name,location,created_at_utc) VALUES('f','Farm','','now')")
        db.execute("INSERT INTO persons(person_id,full_name,created_at_utc) VALUES('p','Operator','now')")
        db.execute("INSERT INTO farm_person_links(farm_id,person_id,role,is_active,assigned_at_utc) VALUES('f','p','FARM_OWNER',1,'now')")
        db.execute("INSERT INTO inventory_categories(category_id,farm_id,name) VALUES('cat','f','Feed')")
        db.execute("INSERT INTO inventory_items(item_id,farm_id,category_id,sku,name,unit) VALUES('item','f','cat','SKU','Feed','kg')")
        db.execute("INSERT INTO inventory_lots(lot_id,farm_id,item_id,lot_code,received_at_utc) VALUES('lot','f','item','LOT','now')")
        for movement_id, movement_type in [('m-feed', 'FEEDING'), ('m-in', 'TRANSFER_IN'), ('m-out', 'TRANSFER_OUT')]:
            db.execute(
                "INSERT INTO inventory_stock_movements(movement_id,farm_id,item_id,lot_id,movement_type,quantity_delta,occurred_at_utc,actor_person_id) "
                "VALUES(?,'f','item','lot',?,1.0,'now','p')",
                (movement_id, movement_type),
            )
        db.commit()
        db.execute('BEGIN')
        with self.assertRaisesRegex(RuntimeError, 'feeding/transfer'):
            migration_preflight_v1(db)
        db.rollback()
        self.assertEqual(db.execute("SELECT COUNT(*) FROM inventory_stock_movements WHERE movement_type IN ('FEEDING','TRANSFER_IN','TRANSFER_OUT')").fetchone()[0], 3)
        self.assertEqual(db.execute("SELECT COUNT(*) FROM inventory_stock_movements").fetchone()[0], 3)


if __name__ == '__main__':
    unittest.main(verbosity=2)

