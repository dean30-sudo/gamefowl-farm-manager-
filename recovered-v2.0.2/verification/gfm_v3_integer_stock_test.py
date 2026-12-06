#!/usr/bin/env python3
"""SQLite contract tests for the GFM v3 integer-base-unit stock ledger."""
import sqlite3
import unittest
from decimal import Decimal

DDL = """
PRAGMA foreign_keys=ON;
CREATE TABLE farms(farm_id TEXT PRIMARY KEY,name TEXT NOT NULL,location TEXT NOT NULL,created_at_utc TEXT NOT NULL);
CREATE TABLE attachments(attachment_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,entity_type TEXT NOT NULL,entity_id TEXT NOT NULL,local_uri TEXT NOT NULL,sha256_hex TEXT NOT NULL,mime_type TEXT NOT NULL,created_at_utc TEXT NOT NULL,FOREIGN KEY(farm_id) REFERENCES farms(farm_id));
CREATE TABLE persons(person_id TEXT PRIMARY KEY,full_name TEXT NOT NULL,contact_note TEXT NOT NULL,is_active INTEGER NOT NULL,created_at_utc TEXT NOT NULL);
CREATE TABLE farm_person_links(farm_id TEXT NOT NULL,person_id TEXT NOT NULL,role TEXT NOT NULL,is_active INTEGER NOT NULL,assigned_at_utc TEXT NOT NULL,PRIMARY KEY(farm_id,person_id),FOREIGN KEY(farm_id) REFERENCES farms(farm_id),FOREIGN KEY(person_id) REFERENCES persons(person_id));
CREATE TABLE v3_inventory_items(item_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,name TEXT NOT NULL,category_code TEXT NOT NULL,base_unit_code TEXT NOT NULL,unit_scale INTEGER NOT NULL,is_active INTEGER NOT NULL,FOREIGN KEY(farm_id) REFERENCES farms(farm_id));
CREATE UNIQUE INDEX index_v3_inventory_items_farm_id_item_id ON v3_inventory_items(farm_id,item_id);
CREATE UNIQUE INDEX index_v3_inventory_items_farm_id_name ON v3_inventory_items(farm_id,name);
CREATE TABLE v3_inventory_lots(lot_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,item_id TEXT NOT NULL,lot_code TEXT NOT NULL,expiry_date TEXT,quality_state TEXT NOT NULL,FOREIGN KEY(farm_id,item_id) REFERENCES v3_inventory_items(farm_id,item_id));
CREATE UNIQUE INDEX index_v3_inventory_lots_farm_id_lot_id ON v3_inventory_lots(farm_id,lot_id);
CREATE INDEX index_v3_inventory_lots_farm_id_item_id ON v3_inventory_lots(farm_id,item_id);
CREATE UNIQUE INDEX index_v3_inventory_lots_farm_id_item_id_lot_code ON v3_inventory_lots(farm_id,item_id,lot_code);
CREATE TABLE v3_stock_movements(movement_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,item_id TEXT NOT NULL,lot_id TEXT,movement_type TEXT NOT NULL,quantity_delta_base_units INTEGER NOT NULL,occurred_at_utc TEXT NOT NULL,recorded_by_person_id TEXT NOT NULL,source_type TEXT NOT NULL,source_id TEXT NOT NULL,idempotency_key TEXT NOT NULL,payload_hash TEXT NOT NULL,FOREIGN KEY(farm_id,item_id) REFERENCES v3_inventory_items(farm_id,item_id),FOREIGN KEY(farm_id,lot_id) REFERENCES v3_inventory_lots(farm_id,lot_id),FOREIGN KEY(farm_id,recorded_by_person_id) REFERENCES farm_person_links(farm_id,person_id));
CREATE UNIQUE INDEX index_v3_stock_movements_farm_id_movement_id ON v3_stock_movements(farm_id,movement_id);
CREATE UNIQUE INDEX index_v3_stock_movements_farm_id_idempotency_key ON v3_stock_movements(farm_id,idempotency_key);
CREATE INDEX index_v3_stock_movements_farm_id_item_id_occurred_at_utc ON v3_stock_movements(farm_id,item_id,occurred_at_utc);
CREATE INDEX index_v3_stock_movements_farm_id_lot_id ON v3_stock_movements(farm_id,lot_id);
CREATE INDEX index_v3_stock_movements_farm_id_recorded_by_person_id ON v3_stock_movements(farm_id,recorded_by_person_id);
CREATE TABLE v3_stock_reversal_cases(reversal_id TEXT NOT NULL PRIMARY KEY,farm_id TEXT NOT NULL,original_movement_id TEXT NOT NULL,inbound_movement_id TEXT NOT NULL,movement_payload_hash TEXT NOT NULL,item_id TEXT NOT NULL,lot_id TEXT NOT NULL,reversed_quantity_base_units INTEGER NOT NULL,physical_count_base_units INTEGER NOT NULL,physical_condition TEXT NOT NULL,inspection_method TEXT NOT NULL,inspected_at_utc TEXT NOT NULL,evidence_reference TEXT NOT NULL,evidence_sha256 TEXT NOT NULL,evidence_mime_type TEXT NOT NULL,actor_person_id TEXT NOT NULL,approver_person_id TEXT NOT NULL,verifier_person_id TEXT NOT NULL,reason TEXT NOT NULL,idempotency_key TEXT NOT NULL,created_at_utc TEXT NOT NULL,FOREIGN KEY(farm_id) REFERENCES farms(farm_id),FOREIGN KEY(farm_id,original_movement_id) REFERENCES v3_stock_movements(farm_id,movement_id),FOREIGN KEY(farm_id,lot_id) REFERENCES v3_inventory_lots(farm_id,lot_id),FOREIGN KEY(farm_id,actor_person_id) REFERENCES farm_person_links(farm_id,person_id),FOREIGN KEY(farm_id,approver_person_id) REFERENCES farm_person_links(farm_id,person_id),FOREIGN KEY(farm_id,verifier_person_id) REFERENCES farm_person_links(farm_id,person_id));
CREATE UNIQUE INDEX index_v3_stock_reversal_cases_farm_id_inbound_movement_id ON v3_stock_reversal_cases(farm_id,inbound_movement_id);
CREATE UNIQUE INDEX index_v3_stock_reversal_cases_farm_id_idempotency_key ON v3_stock_reversal_cases(farm_id,idempotency_key);
CREATE TRIGGER trg_v3_stock_reversal_cases_validate BEFORE INSERT ON v3_stock_reversal_cases BEGIN
 SELECT CASE
 WHEN NEW.reversed_quantity_base_units<=0 OR NEW.physical_count_base_units<0 THEN RAISE(ABORT,'C-10 quantities must be positive')
 WHEN NEW.actor_person_id=NEW.approver_person_id OR NEW.actor_person_id=NEW.verifier_person_id OR NEW.approver_person_id=NEW.verifier_person_id THEN RAISE(ABORT,'C-10 requires three distinct active membership IDs')
 WHEN length(trim(NEW.reason))<8 OR length(trim(NEW.evidence_reference))=0 OR NEW.evidence_reference NOT LIKE 'content://%' OR length(trim(NEW.evidence_mime_type))=0 OR length(trim(NEW.inspected_at_utc))=0 OR julianday(NEW.inspected_at_utc) IS NULL OR NEW.inspection_method NOT IN ('PHYSICAL_COUNT','WEIGH_SCALE','SEALED_PACKAGE_COUNT','OTHER') OR length(trim(NEW.idempotency_key))=0 OR length(trim(NEW.inbound_movement_id))=0 OR length(NEW.evidence_sha256)!=64 OR NEW.evidence_sha256 GLOB '*[^0-9a-fA-F]*' OR length(NEW.movement_payload_hash)!=64 OR NEW.movement_payload_hash GLOB '*[^0-9a-fA-F]*' OR length(trim(NEW.inspection_method))=0 THEN RAISE(ABORT,'C-10 physical inspection evidence is incomplete')
 WHEN NOT EXISTS(SELECT 1 FROM attachments a WHERE a.farm_id=NEW.farm_id AND a.entity_type='STOCK_REVERSAL' AND a.entity_id=NEW.reversal_id AND a.local_uri=NEW.evidence_reference AND lower(a.sha256_hex)=lower(NEW.evidence_sha256) AND a.mime_type=NEW.evidence_mime_type) THEN RAISE(ABORT,'C-10 evidence attachment metadata is missing or does not match')
 WHEN NEW.physical_condition NOT IN ('USABLE','DAMAGED','QUARANTINED','EXPIRED') THEN RAISE(ABORT,'C-10 physical condition is invalid')
 WHEN NEW.physical_condition!=COALESCE((SELECT CASE WHEN expiry_date IS NOT NULL AND expiry_date<substr(NEW.inspected_at_utc,1,10) THEN 'EXPIRED' ELSE quality_state END FROM v3_inventory_lots WHERE farm_id=NEW.farm_id AND lot_id=NEW.lot_id),'') THEN RAISE(ABORT,'C-10 returned stock condition does not match the original lot quality')
 WHEN NOT EXISTS(SELECT 1 FROM v3_stock_movements m WHERE m.farm_id=NEW.farm_id AND m.movement_id=NEW.original_movement_id AND m.item_id=NEW.item_id AND m.lot_id=NEW.lot_id AND m.quantity_delta_base_units<0 AND m.movement_type IN ('STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT')) THEN RAISE(ABORT,'C-10 original movement invalid')
 WHEN NEW.reversed_quantity_base_units>ABS((SELECT quantity_delta_base_units FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND movement_id=NEW.original_movement_id))-COALESCE((SELECT SUM(reversed_quantity_base_units) FROM v3_stock_reversal_cases WHERE farm_id=NEW.farm_id AND original_movement_id=NEW.original_movement_id),0) THEN RAISE(ABORT,'C-10 reversal exceeds original quantity')
 WHEN NEW.physical_count_base_units!=COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND lot_id=NEW.lot_id),0)+NEW.reversed_quantity_base_units THEN RAISE(ABORT,'C-10 physical count does not reconcile')
 WHEN NOT EXISTS(SELECT 1 FROM farm_person_links WHERE farm_id=NEW.farm_id AND person_id=NEW.actor_person_id AND is_active=1) OR NOT EXISTS(SELECT 1 FROM farm_person_links WHERE farm_id=NEW.farm_id AND person_id=NEW.verifier_person_id AND is_active=1) THEN RAISE(ABORT,'C-10 actor and verifier must be active')
 WHEN NOT EXISTS(SELECT 1 FROM farm_person_links WHERE farm_id=NEW.farm_id AND person_id=NEW.approver_person_id AND is_active=1 AND role IN ('FARM_OWNER','MANAGER')) THEN RAISE(ABORT,'C-10 approver must be owner or manager')
 END; END;
CREATE TRIGGER trg_v3_stock_reversal_cases_create_movement AFTER INSERT ON v3_stock_reversal_cases BEGIN
 INSERT INTO v3_stock_movements VALUES(
 NEW.inbound_movement_id,NEW.farm_id,NEW.item_id,NEW.lot_id,'C10_REVERSAL_INBOUND',
 NEW.reversed_quantity_base_units,NEW.created_at_utc,NEW.actor_person_id,'C10_REVERSAL',
 NEW.reversal_id,'C10:'||NEW.idempotency_key,NEW.movement_payload_hash);
END;
CREATE TRIGGER trg_v3_stock_reversal_cases_append_only_update BEFORE UPDATE ON v3_stock_reversal_cases BEGIN SELECT RAISE(ABORT,'v3_stock_reversal_cases is append-only'); END;
CREATE TRIGGER trg_v3_stock_reversal_cases_append_only_delete BEFORE DELETE ON v3_stock_reversal_cases BEGIN SELECT RAISE(ABORT,'v3_stock_reversal_cases is append-only'); END;
CREATE TRIGGER trg_v3_c10_evidence_attachments_append_only_update BEFORE UPDATE ON attachments WHEN OLD.entity_type='STOCK_REVERSAL' BEGIN SELECT RAISE(ABORT,'C-10 evidence attachments are append-only'); END;
CREATE TRIGGER trg_v3_c10_evidence_attachments_append_only_delete BEFORE DELETE ON attachments WHEN OLD.entity_type='STOCK_REVERSAL' BEGIN SELECT RAISE(ABORT,'C-10 evidence attachments are append-only'); END;
CREATE TRIGGER trg_v3_stock_movements_append_only_update BEFORE UPDATE ON v3_stock_movements BEGIN SELECT RAISE(ABORT,'v3_stock_movements is append-only'); END;
CREATE TRIGGER trg_v3_stock_movements_append_only_delete BEFORE DELETE ON v3_stock_movements BEGIN SELECT RAISE(ABORT,'v3_stock_movements is append-only'); END;
CREATE TRIGGER trg_v3_stock_active_item_guard BEFORE INSERT ON v3_stock_movements
WHEN NOT EXISTS(SELECT 1 FROM v3_inventory_items i WHERE i.farm_id=NEW.farm_id AND i.item_id=NEW.item_id AND i.is_active=1)
BEGIN SELECT RAISE(ABORT,'Inactive inventory item cannot receive stock movements'); END;
CREATE TRIGGER trg_v3_stock_movement_sign_guard BEFORE INSERT ON v3_stock_movements BEGIN
 SELECT CASE WHEN NEW.quantity_delta_base_units=0 THEN RAISE(ABORT,'Stock quantity cannot be zero')
 WHEN NEW.movement_type IN ('GOODS_RECEIPT','ADJUSTMENT_IN') AND NEW.quantity_delta_base_units<0 THEN RAISE(ABORT,'Inbound stock movement must be positive')
 WHEN NEW.movement_type IN ('STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT') AND NEW.quantity_delta_base_units>0 THEN RAISE(ABORT,'Outbound stock movement must be negative')
 WHEN NEW.movement_type='REVERSAL_INBOUND' THEN RAISE(ABORT,'C-10 disabled: legacy reversal movement type is not supported')
 WHEN NEW.movement_type='C10_REVERSAL_INBOUND' AND (NEW.quantity_delta_base_units<0 OR NOT EXISTS(
   SELECT 1 FROM v3_stock_reversal_cases c WHERE c.farm_id=NEW.farm_id AND c.inbound_movement_id=NEW.movement_id
   AND c.item_id=NEW.item_id AND c.lot_id=NEW.lot_id AND c.reversed_quantity_base_units=NEW.quantity_delta_base_units
   AND c.actor_person_id=NEW.recorded_by_person_id AND c.movement_payload_hash=NEW.payload_hash
   AND NEW.source_type='C10_REVERSAL' AND NEW.source_id=c.reversal_id
   AND NEW.idempotency_key='C10:'||c.idempotency_key AND NEW.occurred_at_utc=c.created_at_utc
   AND c.original_movement_id!=NEW.movement_id))
   THEN RAISE(ABORT,'C-10 reversal movement requires a matching evidence-backed reversal case')
 WHEN NEW.movement_type NOT IN ('GOODS_RECEIPT','ADJUSTMENT_IN','STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT','C10_REVERSAL_INBOUND') THEN RAISE(ABORT,'Unsupported v3 stock movement type') END; END;
CREATE TRIGGER trg_v3_stock_no_negative_balance BEFORE INSERT ON v3_stock_movements WHEN NEW.quantity_delta_base_units<0 BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND item_id=NEW.item_id),0)+NEW.quantity_delta_base_units<0 THEN RAISE(ABORT,'Stock item balance cannot become negative')
 WHEN NEW.lot_id IS NOT NULL AND COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND lot_id=NEW.lot_id),0)+NEW.quantity_delta_base_units<0 THEN RAISE(ABORT,'Stock lot balance cannot become negative')
 WHEN NEW.lot_id IS NOT NULL AND EXISTS(SELECT 1 FROM v3_inventory_lots l WHERE l.farm_id=NEW.farm_id AND l.lot_id=NEW.lot_id AND (l.quality_state!='USABLE' OR (l.expiry_date IS NOT NULL AND l.expiry_date<substr(NEW.occurred_at_utc,1,10)))) THEN RAISE(ABORT,'Expired or unusable lot cannot be issued') END; END;
CREATE TRIGGER trg_v3_inventory_item_scale_guard BEFORE INSERT ON v3_inventory_items WHEN NEW.unit_scale<=0 OR length(trim(NEW.base_unit_code))=0 BEGIN SELECT RAISE(ABORT,'Inventory base unit and positive scale are required'); END;
CREATE TRIGGER trg_v3_inventory_lot_quality_guard BEFORE INSERT ON v3_inventory_lots WHEN NEW.quality_state NOT IN ('USABLE','DAMAGED','QUARANTINED','EXPIRED') BEGIN SELECT RAISE(ABORT,'Unsupported inventory lot quality state'); END;
"""

class V3StockContractTests(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(":memory:")
        self.db.executescript(DDL)
        self.attachment_attempt = 0
        self.db.execute("INSERT INTO farms VALUES('f','Farm','','t')")
        self.db.execute("INSERT INTO persons VALUES('p','Operator','',1,'t')")
        self.db.execute("INSERT INTO persons VALUES('o','Owner','',1,'t')")
        self.db.execute("INSERT INTO persons VALUES('v','Verifier','',1,'t')")
        self.db.execute("INSERT INTO persons VALUES('h','Handler','',1,'t')")
        self.db.execute("INSERT INTO farm_person_links VALUES('f','p','HANDLER',1,'t')")
        self.db.execute("INSERT INTO farm_person_links VALUES('f','o','FARM_OWNER',1,'t')")
        self.db.execute("INSERT INTO farm_person_links VALUES('f','v','HANDLER',1,'t')")
        self.db.execute("INSERT INTO farm_person_links VALUES('f','h','HANDLER',1,'t')")
        self.db.execute("INSERT INTO v3_inventory_items VALUES('i','f','Feed','FEED','GRAM',1000,1)")
        self.db.execute("INSERT INTO v3_inventory_lots VALUES('l','f','i','LOT-1','2027-12-31','USABLE')")

    def tearDown(self):
        self.db.close()

    def movement(self, mid, kind, delta, key):
        self.db.execute("INSERT INTO v3_stock_movements VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            (mid,'f','i','l',kind,delta,'2026-12-01T00:00:00Z','p','TEST','ref',key,'hash-'+key))

    def test_inactive_item_cannot_receive_stock(self):
        self.db.execute("UPDATE v3_inventory_items SET is_active=0 WHERE item_id='i'")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"Inactive inventory item"):
            self.movement("m1","GOODS_RECEIPT",1000,"k1")

    def test_stock_quantity_is_integer(self):
        cols={r[1]:r[2] for r in self.db.execute("PRAGMA table_info(v3_stock_movements)")}
        self.assertEqual(cols["quantity_delta_base_units"],"INTEGER")

    def test_receipt_and_issue_balance(self):
        self.movement("m1","GOODS_RECEIPT",1000,"k1")
        self.movement("m2","STOCK_ISSUE",-1000,"k2")
        self.assertEqual(self.db.execute("SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE lot_id='l'").fetchone()[0],0)

    def test_negative_balance_is_rejected(self):
        self.movement("m1","GOODS_RECEIPT",1000,"k1")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"negative"):
            self.movement("m2","STOCK_ISSUE",-1001,"k2")

    def test_mixed_lot_and_unallocated_issues_cannot_overdraw_item_aggregate(self):
        self.movement("lot-receipt", "GOODS_RECEIPT", 1000, "k1")
        self.db.execute("""INSERT INTO v3_stock_movements VALUES(
            'unallocated-receipt','f','i',NULL,'GOODS_RECEIPT',1000,
            '2026-12-01T00:00:01Z','p','TEST','unallocated-receipt','k2','hash-k2')""")
        self.db.execute("""INSERT INTO v3_stock_movements VALUES(
            'unallocated-issue','f','i',NULL,'STOCK_ISSUE',-1500,
            '2026-12-01T00:00:02Z','p','TEST','unallocated-issue','k3','hash-k3')""")
        with self.assertRaisesRegex(sqlite3.IntegrityError, "Stock item balance cannot become negative"):
            self.db.execute("""INSERT INTO v3_stock_movements VALUES(
                'lot-issue-overdraw','f','i','l','STOCK_ISSUE',-1000,
                '2026-12-01T00:00:03Z','p','TEST','lot-issue-overdraw','k4','hash-k4')""")
        self.assertEqual(
            self.db.execute("SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id='f' AND item_id='i'").fetchone()[0],
            500,
        )
        self.assertEqual(
            self.db.execute("SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id='f' AND lot_id='l'").fetchone()[0],
            1000,
        )
        self.db.execute("""INSERT INTO v3_stock_movements VALUES(
            'lot-issue-valid','f','i','l','STOCK_ISSUE',-500,
            '2026-12-01T00:00:04Z','p','TEST','lot-issue-valid','k5','hash-k5')""")
        self.assertEqual(
            self.db.execute("SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id='f' AND item_id='i'").fetchone()[0],
            0,
        )

    def test_unusable_lot_is_not_issued(self):
        self.db.execute("UPDATE v3_inventory_lots SET quality_state='DAMAGED' WHERE lot_id='l'")
        self.movement("m1","GOODS_RECEIPT",1000,"k1")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"unusable"):
            self.movement("m2","STOCK_ISSUE",-1,"k2")

    def test_expired_lot_is_not_issued(self):
        self.db.execute("UPDATE v3_inventory_lots SET expiry_date='2025-01-01' WHERE lot_id='l'")
        self.movement("m1","GOODS_RECEIPT",1000,"k1")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"unusable"):
            self.movement("m2","STOCK_ISSUE",-1,"k2")

    def test_movement_sign_is_enforced(self):
        # Seed enough stock so the balance guard does not mask the movement-sign guard.
        self.movement("seed","GOODS_RECEIPT",1000,"seed")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"positive"):
            self.movement("m1","GOODS_RECEIPT",-1,"k1")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"negative"):
            self.movement("m2","STOCK_ISSUE",1,"k2")

    def test_movements_are_append_only(self):
        self.movement("m1","GOODS_RECEIPT",1000,"k1")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"append-only"):
            self.db.execute("UPDATE v3_stock_movements SET quantity_delta_base_units=2 WHERE movement_id='m1'")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"append-only"):
            self.db.execute("DELETE FROM v3_stock_movements WHERE movement_id='m1'")

    def test_c10_reversal_inbound_remains_disabled(self):
        with self.assertRaisesRegex(sqlite3.IntegrityError,"C-10 disabled"):
            self.movement("m1","REVERSAL_INBOUND",1,"k1")


    def _prepare_reversal(self):
        self.movement("m1", "GOODS_RECEIPT", 1000, "k1")
        self.movement("m2", "STOCK_ISSUE", -400, "k2")

    def _insert_c10_case(self, reversed_qty=400, physical_count=1000, actor="p", approver="o", verifier="v",
                         attachment_mime="image/jpeg", case_mime="image/jpeg",
                         inspected_at="2026-12-01T00:00:00Z", evidence_reference="content://evidence/photo-1",
                         reason="correction after physical inspection",
                         movement_payload_hash="bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                         physical_condition="USABLE"):
        self.attachment_attempt += 1
        attachment_id = f"att-c10-{self.attachment_attempt}"
        self.db.execute("INSERT INTO attachments VALUES(?,?,?,?,?,?,?,?)",
            (attachment_id,"f","STOCK_REVERSAL","c10-1",evidence_reference,"a"*64,attachment_mime,"2026-12-01T00:00:01Z"))
        self.db.execute("""INSERT INTO v3_stock_reversal_cases VALUES(
            'c10-1','f','m2','c10m-1',?,'i','l',?,?,?,'PHYSICAL_COUNT',
            ?,?,?,?,?,?,?,?,'c10-key','2026-12-01T00:00:01Z')""",
            (movement_payload_hash, reversed_qty, physical_count, physical_condition, inspected_at, evidence_reference,
             "a"*64, case_mime, actor, approver, verifier, reason))

    def test_c10_reversal_requires_three_separate_accounts_and_reconciles(self):
        self._prepare_reversal()
        self._insert_c10_case()
        balance=self.db.execute("SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE lot_id='l'").fetchone()[0]
        self.assertEqual(balance,1000)
        self.assertEqual(self.db.execute("SELECT COUNT(*) FROM v3_stock_reversal_cases").fetchone()[0],1)
        movement=self.db.execute("SELECT source_type,source_id,idempotency_key,payload_hash,occurred_at_utc FROM v3_stock_movements WHERE movement_id='c10m-1'").fetchone()
        self.assertEqual(movement,("C10_REVERSAL","c10-1","C10:c10-key","b"*64,"2026-12-01T00:00:01Z"))


    def test_c10_evidence_attachment_is_append_only(self):
        self._prepare_reversal()
        self._insert_c10_case()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"evidence attachments are append-only"):
            self.db.execute("DELETE FROM attachments WHERE entity_type='STOCK_REVERSAL'")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"evidence attachments are append-only"):
            self.db.execute("UPDATE attachments SET sha256_hex='bad' WHERE entity_type='STOCK_REVERSAL'")

    def test_c10_rejects_evidence_mime_mismatch(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"evidence attachment metadata"):
            self._insert_c10_case(case_mime="image/png")


    def test_c10_rejects_invalid_inspection_timestamp(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"physical inspection evidence"):
            self._insert_c10_case(inspected_at="not-a-date")

    def test_c10_requires_content_uri_evidence(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"physical inspection evidence"):
            self._insert_c10_case(evidence_reference="file:///tmp/evidence.jpg")

    def test_c10_rejects_short_reason(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"physical inspection evidence"):
            self._insert_c10_case(reason="bad")

    def test_c10_requires_sha256_movement_payload_hash(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"physical inspection evidence"):
            self._insert_c10_case(movement_payload_hash="not-a-sha256")

    def test_c10_rejects_duplicate_people(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"three distinct"):
            self._insert_c10_case(verifier="p")

    def test_c10_rejects_non_owner_approver(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"owner or manager"):
            self._insert_c10_case(approver="h")

    def test_c10_rejects_physical_count_mismatch(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"does not reconcile"):
            self._insert_c10_case(physical_count=999)

    def test_c10_rejects_mixed_quality_in_same_lot(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"does not match the original lot quality"):
            self._insert_c10_case(physical_condition="DAMAGED")

    def test_c10_requires_expired_condition_after_lot_expiry(self):
        self._prepare_reversal()
        self.db.execute("UPDATE v3_inventory_lots SET expiry_date='2026-11-30' WHERE lot_id='l'")
        with self.assertRaisesRegex(sqlite3.IntegrityError,"does not match the original lot quality"):
            self._insert_c10_case(physical_condition="USABLE")
        self._insert_c10_case(physical_condition="EXPIRED")

    def test_c10_rejects_over_reversal(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"exceeds original"):
            self._insert_c10_case(reversed_qty=401, physical_count=1001)

    def test_c10_movement_requires_matching_case(self):
        self._prepare_reversal()
        with self.assertRaisesRegex(sqlite3.IntegrityError,"matching evidence-backed"):
            self.db.execute("""INSERT INTO v3_stock_movements VALUES(
                'c10m-orphan','f','i','l','C10_REVERSAL_INBOUND',1,
                '2026-12-01T00:00:01Z','p','C10_REVERSAL','missing','orphan','hash')""")

    def test_idempotency_key_is_unique_per_farm(self):
        self.movement("m1","GOODS_RECEIPT",1000,"same")
        with self.assertRaises(sqlite3.IntegrityError):
            self.movement("m2","GOODS_RECEIPT",1000,"same")

    def test_decimal_scale_conversion_is_exact(self):
        self.assertEqual(Decimal("1.250")*Decimal(1000),Decimal(1250))
        self.assertNotEqual(Decimal("1.251")*Decimal(100),(Decimal("1.251")*Decimal(100)).to_integral_value())

if __name__=="__main__":
    unittest.main(verbosity=2)
