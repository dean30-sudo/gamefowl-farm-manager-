# GFM v2 SQLite Verification — 2026-11-30

## Environment and source

- Source: extracted user-uploaded `GFM_v2.zip`.
- ZIP SHA-256: `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`.
- Room version: 2.
- SQL asset: `app/src/main/assets/gfm_schema_v2.sql`.
- SQL asset size: 1,036 lines, 41 `CREATE TRIGGER IF NOT EXISTS` declarations, 3 `CREATE VIEW IF NOT EXISTS` declarations.
- Runtime used for this verification: Python 3 standard library `sqlite3`.

## Commands executed

```bash
python3 verification/sqlite_contract_test.py
python3 -m py_compile verification/sqlite_contract_test.py
```

## Results

**7/7 SQLite contract tests PASS.**

1. `test_aggregate_assignment_and_outcome_exact_capacity_boundaries`
2. `test_c07_deceased_correction_requires_active_owner_review`
3. `test_c07_reserved_successor_self_review_and_resolved_immutability`
4. `test_c10_reversal_quantity_roles_and_three_person_boundary`
5. `test_fresh_schema_integrity_and_scope`
6. `test_legacy_feeding_and_transfer_migration_guard_is_non_destructive`
7. `test_legacy_per_egg_migration_guard_is_non_destructive`

Python syntax compilation: PASS.

## Interpretation

These checks validate the v2 SQL contract using Python's SQLite engine. They do not execute Room's migration classes, Android framework behavior, Compose UI, device installation, app startup, accessibility, localization, or backup/restore.

The later Dropbox v3 handoff reports 1,130 SQL lines, 45 triggers and 3 views with 14/14 SQLite tests. Those are separate historical v3 claims and must not be attributed to this v2 source.

## Current build limitation

No Gradle build was run in this verification. The wrapper previously failed to download Gradle 8.13 because DNS resolution for `services.gradle.org` failed; Android SDK/ADB are not available in the current execution environment.
