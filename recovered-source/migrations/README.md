# SQLite Incremental Migrations (`v2.0.0 -> v2.0.1`)

`RoomDatabase` keeps `version = 1` across `v2.0.0` and `v2.0.1` because table columns, primary keys, and foreign keys are unchanged. The `v2.0.1` hardening pass tightened `trg_c07_correction_review_guard` and added SQLite triggers for pedigree lineage, PO-06 pairing/observed-breeding/parentage integrity, Hatch count validation, Health XOR continuity, and positive feeding quantities.

## Usage on an Existing `v2.0.0` SQLite File

Run idempotently against an offline backup or pre-existing v2.0.0 SQLite database:

```bash
sqlite3 gfm_farm_offline.db < migrations/001_v2_0_0_to_v2_0_1_triggers.sql
```

## Notes

- **Idempotency:** Safe to execute repeatedly (`DROP TRIGGER IF EXISTS` followed by `CREATE TRIGGER` for the modified C-07 review guard; `CREATE TRIGGER IF NOT EXISTS` for all newly introduced v2.0.1 triggers).
- **Non-Destructive:** Zero `ALTER TABLE`, `DROP TABLE`, `UPDATE`, or `DELETE` operations on user rows.
- **Verification:** Covered by `verification/test_sqlite_contract.py` (`test_incremental_migration_upgrades_v2_0_0_triggers_without_data_loss`).

