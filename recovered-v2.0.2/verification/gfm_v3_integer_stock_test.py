#!/usr/bin/env python3
"""SQLite contract tests for the GFM v3 integer-base-unit stock ledger."""
import sqlite3
import unittest
from decimal import Decimal

DDL = """
PRAGMA foreign_keys=ON;
CREATE TABLE farms(farm_id TEXT PRIMARY KEY,name TEXT NOT NULL,location TEXT NOT NULL,created_at_utc TEXT NOT NULL);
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
CREATE TRIGGER trg_v3_stock_movements_append_only_update BEFORE UPDATE ON v3_stock_movements BEGIN SELECT RAISE(ABORT,'v3_stock_movements is append-only'); END;
CREATE TRIGGER trg_v3_stock_movements_append_only_delete BEFORE DELETE ON v3_stock_movements BEGIN SELECT RAISE(ABORT,'v3_stock_movements is append-only'); END;
CREATE TRIGGER trg_v3_stock_active_item_guard BEFORE INSERT ON v3_stock_movements
WHEN NOT EXISTS(SELECT 1 FROM v3_inventory_items i WHERE i.farm_id=NEW.farm_id AND i.item_id=NEW.item_id AND i.is_active=1)
BEGIN SELECT RAISE(ABORT,'Inactive inventory item cannot receive stock movements'); END;
CREATE TRIGGER trg_v3_stock_movement_sign_guard BEFORE INSERT ON v3_stock_movements BEGIN
 SELECT CASE WHEN NEW.quantity_delta_base_units=0 THEN RAISE(ABORT,'Stock quantity cannot be zero')
 WHEN NEW.movement_type IN ('GOODS_RECEIPT','ADJUSTMENT_IN') AND NEW.quantity_delta_base_units<0 THEN RAISE(ABORT,'Inbound stock movement must be positive')
 WHEN NEW.movement_type IN ('STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT') AND NEW.quantity_delta_base_units>0 THEN RAISE(ABORT,'Outbound stock movement must be negative')
 WHEN NEW.movement_type='REVERSAL_INBOUND' THEN RAISE(ABORT,'C-10 disabled in v3')
 WHEN NEW.movement_type NOT IN ('GOODS_RECEIPT','ADJUSTMENT_IN','STOCK_ISSUE','VACCINATION_USAGE','ADJUSTMENT_OUT','REVERSAL_INBOUND') THEN RAISE(ABORT,'Unsupported v3 stock movement type') END; END;
CREATE TRIGGER trg_v3_stock_no_negative_balance BEFORE INSERT ON v3_stock_movements WHEN NEW.quantity_delta_base_units<0 BEGIN
 SELECT CASE WHEN NEW.lot_id IS NOT NULL AND COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND lot_id=NEW.lot_id),0)+NEW.quantity_delta_base_units<0 THEN RAISE(ABORT,'Stock lot balance cannot become negative')
 WHEN NEW.lot_id IS NULL AND COALESCE((SELECT SUM(quantity_delta_base_units) FROM v3_stock_movements WHERE farm_id=NEW.farm_id AND item_id=NEW.item_id),0)+NEW.quantity_delta_base_units<0 THEN RAISE(ABORT,'Stock item balance cannot become negative')
 WHEN NEW.lot_id IS NOT NULL AND EXISTS(SELECT 1 FROM v3_inventory_lots l WHERE l.farm_id=NEW.farm_id AND l.lot_id=NEW.lot_id AND (l.quality_state!='USABLE' OR (l.expiry_date IS NOT NULL AND l.expiry_date<substr(NEW.occurred_at_utc,1,10)))) THEN RAISE(ABORT,'Expired or unusable lot cannot be issued') END; END;
CREATE TRIGGER trg_v3_inventory_item_scale_guard BEFORE INSERT ON v3_inventory_items WHEN NEW.unit_scale<=0 OR length(trim(NEW.base_unit_code))=0 BEGIN SELECT RAISE(ABORT,'Inventory base unit and positive scale are required'); END;
CREATE TRIGGER trg_v3_inventory_lot_quality_guard BEFORE INSERT ON v3_inventory_lots WHEN NEW.quality_state NOT IN ('USABLE','DAMAGED','QUARANTINED','EXPIRED') BEGIN SELECT RAISE(ABORT,'Unsupported inventory lot quality state'); END;
"""

class V3StockContractTests(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(":memory:")
        self.db.executescript(DDL)
        self.db.execute("INSERT INTO farms VALUES('f','Farm','','t')")
        self.db.execute("INSERT INTO persons VALUES('p','Operator','',1,'t')")
        self.db.execute("INSERT INTO farm_person_links VALUES('f','p','HANDLER',1,'t')")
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

    def test_idempotency_key_is_unique_per_farm(self):
        self.movement("m1","GOODS_RECEIPT",1000,"same")
        with self.assertRaises(sqlite3.IntegrityError):
            self.movement("m2","GOODS_RECEIPT",1000,"same")

    def test_decimal_scale_conversion_is_exact(self):
        self.assertEqual(Decimal("1.250")*Decimal(1000),Decimal(1250))
        self.assertNotEqual(Decimal("1.251")*Decimal(100),(Decimal("1.251")*Decimal(100)).to_integral_value())

if __name__=="__main__":
    unittest.main(verbosity=2)
