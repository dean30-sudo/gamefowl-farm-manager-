# GFM v3 Overlay Against the Recovered Full v2 SQL Schema

Date: 2026-11-30

## Objective
Validate the proposed v3 C-07 and C-10 trigger overlay against the actual recovered v2 SQL asset, not only the minimal schema used by the committed standalone test harness.

## Input
- Recovered source: `GFM_v2.0.2_Repaired/app/src/main/assets/gfm_schema_v2.sql`
- Repaired archive SHA-256: `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`
- v2 schema asset: full SQL schema for the recovered Room v2 source.

## Checks executed in the current Python/SQLite environment
- Created a fresh SQLite database by executing the complete v2 SQL asset.
- Seeded a farm, three farm memberships, one bird, its original status event, and an open correction case.
- Applied the v3 SQL overlay statements.
- Approved the C-07 case and asserted exactly one successor event was created with:
  - reserved successor event ID
  - proposed status
  - reviewer ID and review timestamp
  - original request reason preserved verbatim
  - source event referenced in `supersedes_event_id`
  - `is_correction_successor = 1`
- Confirmed C-10 `REVERSAL_INBOUND` movement insertion is rejected by the v3 fail-closed trigger.
- Confirmed `PRAGMA foreign_key_check` returns no violations after the C-07 operation.

## Result
<badge>PASS</badge> C-07 database-owned successor creation and C-10 inbound fail-closed guard worked against the full recovered v2 SQL schema.

## Scope limitation
This is a SQLite SQL-overlay smoke test. It does not validate Room's generated schema identity hash, the Kotlin migration class compilation, the complete DAO/repository graph, or Android device execution. The C-10 request-table guard is present in the overlay and has a dedicated minimal-schema test; the full-schema smoke above exercises the earlier inbound movement guard because the legacy repository creates that movement first inside its transaction.

## Next gate
Before enabling migration in the app, complete the full Room entity/DAO/repository import, remove the repository's manual C-07 successor insert, register `MIGRATION_2_3` in the actual `@Database(version = 3)` provider, generate schema v3 via KSP, and run Room MigrationTestHelper against a real exported v2 schema.
