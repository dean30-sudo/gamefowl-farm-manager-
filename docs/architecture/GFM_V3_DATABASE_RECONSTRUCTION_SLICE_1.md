# GFM v3 Database Reconstruction — Integration Slice 1

## Objective
Introduce the first executable v2→v3 database hardening slice on an isolated branch, without changing the scaffold or reconstruction branches.

## Branch
`integration/gfm-v3-database` (created from `reconstruction/gfm-v3`).

## Verified source facts
- The recovered v2 Room database is version 2 and declares `MIGRATION_1_2`; no v2→v3 migration or Room v3 schema snapshot exists in the uploaded source.
- v2 C-07 approval updates the case and manually inserts a successor status event in the repository transaction. The reason is rewritten as an approval summary instead of preserving the original case reason.
- v2 C-07 database triggers validate successor event identity/farm/bird/case state but do not make the database itself the sole successor-event creator.
- v2 C-10 checks three different person-ID strings and an approver role, but the schema has no independently verifiable physical-inspection evidence. Distinct IDs do not prove distinct humans.

## Implemented v3 migration contract
File: `app/src/main/java/com/dean/gamefowlmanager/data/local/migration/GfmMigrations.kt`
- Adds Room migration 2→3 as an explicit, transactional migration.
- Preflights all already-approved C-07 cases. If a successor event is missing or mismatched, migration throws before DDL rather than fabricating history.
- Adds one database-owned AFTER UPDATE trigger. It creates exactly one successor event after a case transitions to APPROVED, uses the reserved event ID, preserves the original request reason, records reviewer and review timestamp, and references the source event.
- Keeps status events append-only.
- Preserves historical C-10 reversal rows but rejects new reversal requests and REVERSAL_INBOUND movements until independent human verification can be enforced.
- Runs `PRAGMA foreign_key_check` before completing.

SQL overlay: `app/src/main/assets/gfm_schema_v3_migration_2_3.sql`.

## Test harness
`verification/gfm_v3_migration_contract_test.py` exercises the overlay against a minimal SQLite schema with foreign keys and C-07 guard behavior. It tests:
1. Approved C-07 case creates one exact successor and preserves original request reason.
2. Rejected case creates no successor.
3. Successor cannot be inserted before approval.
4. C-10 reversal request is rejected.
5. C-10 reversal inbound movement is rejected.
6. Existing status events remain append-only.

This is a SQLite contract harness, not a Room-generated schema validation or Android instrumentation test.

## Integration limitations
- The current v3 app shell still does not contain the full Room entity/DAO/repository graph. This migration file is not yet wired into a concrete `@Database(version=3)` provider.
- The migration must be paired with the exact Room v2 entity model and generated schema snapshot before Room can verify identity hashes and validate the resulting schema.
- The repository approval method must remove its manual successor-event insert before the migration is enabled, otherwise the new trigger and repository can attempt duplicate inserts.
- C-10 reversal UI/API must be disabled and surface an explicit unavailable state; this migration is a database guard, not a finished UI workflow.
- Full Gradle/KSP compilation and emulator/device migration tests remain outstanding because the current runtime cannot download Gradle 8.13 and has no Android SDK/emulator configured.

## Actions completed
- Created isolated integration branch.
- Added Kotlin migration source, SQL overlay, and SQLite test harness.
- No changes to the main/default branch, baseline branch, or existing reconstruction branch.
- No APK build, deployment, or Notion write performed.
