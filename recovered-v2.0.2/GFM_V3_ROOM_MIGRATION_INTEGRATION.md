# GFM Room v2→v3 migration integration — isolated reconstruction

**Base:** `fix/gfm-v2.0.2-active-session-context` (recovered and hardened v2 source)  
**Branch:** `feature/gfm-v3-room-migration-integration`  
**App version:** 2.0.2; **Room schema version:** 3  
**Status:** integration source committed; CI and emulator verification pending.

## Provenance boundary

This branch is built on the recovered v2.0.2 source snapshot and its exported Room schema v2. It does not claim that the missing historical final v3 worktree has been recovered byte-for-byte. The migration code is a separately identified reconstruction based on the v3 migration slice and contract documents in `integration/gfm-v3-database`. The original Dropbox files and GitHub `main` remain unchanged.

## Integration changes

1. Copied `GfmMigrations.MIGRATION_2_3` and the SQL overlay into the recovered app's Kotlin/asset source paths.
2. Changed `GfmDatabase` to Room version 3 and registered both `MIGRATION_1_2` and `MIGRATION_2_3`.
3. Installed the database-owned C-07 approval successor trigger and C-10 fail-closed triggers in `GfmSchemaContract` so fresh v3 databases and reopened v3 databases receive the same guards as migrated databases.
4. Removed the repository-side C-07 successor event insert. The repository still updates the correction case and writes activity/audit records in the same Room transaction; the database trigger is now the only successor-event writer.
5. Tightened migration preflight to reject approved historical cases with missing/mismatched successor identity, status, effective timestamp, reviewer, successor flag or source-event reference. It intentionally does not rewrite historical v2 reason text, because v2 stored an approval-summary reason.
6. Aligned the SQL overlay with the Kotlin migration by dropping the old v2 C-10 inbound/request trigger names and any prior v3 trigger names before creating the canonical v3 fail-closed triggers.
7. Added Python SQLite migration contract tests, including preflight acceptance/rejection and overlay idempotence against both a minimal schema and the full recovered v2 SQL asset.
8. Added a Room `MigrationTestHelper` Android instrumentation test for v2→v3, C-07 database-owned successor creation, C-10 fail-closed behavior, and foreign-key integrity. Fresh v3 database tests also assert the v3 triggers are installed.
9. Configured schema JSON as Android test assets so the v2 and KSP-generated v3 Room schema snapshots can be validated by `MigrationTestHelper`.
10. Added the v3 integer-base-unit stock entity graph (`V3InventoryItemEntity`, `V3InventoryLotEntity`, `V3StockMovementEntity`), DAO/provider, additive v2→v3 table creation, and database-level append-only/sign/balance/expiry guards. The guard installer is invoked on migration, fresh database creation, and reopen. New stock writes are routed through `V3StockRepository`; legacy REAL-valued stock remains historical until a per-item unit-scale reconciliation is approved.

## Important contract details

- Existing approved v2 C-07 cases must already have their repository-created successor event. The migration fails closed if one is missing or mismatched; it does not fabricate historical audit events.
- New v3 approvals create exactly one successor through the database trigger, preserve the original immutable correction reason, use the reviewer and review timestamp, and supersede the source event. Reviewer notes remain in review metadata.
- C-10 reversal requests and `REVERSAL_INBOUND` movements remain disabled. Historical rows are preserved; new writes fail closed.
- Feeding remains observation-only and does not deduct stock.

## Verification pipeline

The branch workflow now runs:
- Active-session/farm isolation static tests.
- Recovered v2 SQLite contract tests.
- v3 migration contract tests against the minimal migration harness.
- v3 overlay tests against the full recovered v2 SQL schema, including sentinel-trigger preservation and C-10 guards.
- Gradle 8.13 wrapper, Room/KSP compilation, unit-test task, debug APK assembly, and Android test APK assembly.
- Android API 36 emulator `connectedDebugAndroidTest` for actual Room migration and database callback tests.
- Debug APK and generated Room schema v3 JSON upload as CI artifacts on successful build.

## Acceptance limits

This is an isolated Room v3 reconstruction candidate, not a release approval. It must pass the full CI and emulator jobs, and the generated `3.json` must be reviewed against schema v2. The historical v3 handoff claims are not substituted for these current branch results. Release signing, Burmese feature localization, backup/restore, accessibility and full manual product acceptance remain separate gates.