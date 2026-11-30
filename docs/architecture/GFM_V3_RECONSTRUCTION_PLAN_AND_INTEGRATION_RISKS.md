# GFM v3 Reconstruction Plan and Integration Risk Review

**Status:** Evidence-based engineering plan; no v3 source reconstruction or Android implementation is claimed complete.  
**Review date:** 2026-11-30  
**Target branch:** `architecture/project-scaffold-v1`  
**Baseline:** Uploaded `GFM_v2.zip`, extracted project `GFM_v2.0.2_Repaired`

## 1. Objective

Recover a reproducible GFM v3 source baseline without silently combining incomplete v3 handoff fragments with unrelated v2 files. Preserve v2 as the verified source baseline, then reconstruct v3 in a separately identified, reviewable sequence.

## 2. Evidence and provenance

### Locally available v2 source

The uploaded ZIP is available in the current execution environment and contains:
- Room database version 2 and schema snapshot `2.json`.
- `app/src/main/assets/gfm_schema_v2.sql`.
- Kotlin Room entities, DAOs, repositories, screens, navigation, and policy code.
- Gradle wrapper files and a Python SQLite contract test.

The local v2 Python contract suite currently passes **7/7**. The archive does not contain a v3 schema snapshot, v3 SQL asset, or a Room v2→v3 migration implementation.

### Dropbox v3 handoff records

The Dropbox handoff's `DOCS__SCHEMA_MIGRATION_CONTRACT.md` describes a v3 contract:
- v2 SQL SHA-256: `8ffd887a976a4075a7f2d3ee25528451f94b5e9ff8b6c71c20647f8afc2955aa`
- generated v3 SQL SHA-256: `a38ed5f7f476528dba304ce123a4f98c689b36ea9847e6c83b38bb991e8f2437`
- 1,130 SQL lines, 45 triggers, 3 views.
- v2→v3 is intended to refresh only GFM-owned trigger/view definitions, backfill missing valid C-07 successor events, reject conflicting successor data, and check foreign keys.
- Reported Python SQLite suite: 14/14.
- Reported Room/schema and Android instrumentation sources compiled, but actual Room fresh-create/migration execution was not performed on an emulator/device.

**Cross-check completed in this session:** the uploaded local v2 SQL asset hashes to `8ffd887a976a4075a7f2d3ee25528451f94b5e9ff8b6c71c20647f8afc2955aa`, exactly matching the v2 SQL hash in the handoff. Its measured inventory is 1,036 lines, 41 triggers, and 3 views. This establishes that the local v2 SQL asset is the same byte-level input claimed by the handoff; it does not establish that all Kotlin/Room source files are identical.\n\nThe handoff's `SOURCE__tools__generate_v3_contract.py` was directly inspected. It reads v2 SQL and `GfmDatabase.kt`, applies text-block replacements, derives the app-owned trigger/view refresh list, checks SQL/Kotlin inventory equality, and writes v3 SQL.

**Important provenance limitation:** The generator source is available as extracted Dropbox text, but the complete exact v3 Room database/entities/repository source and schema snapshots are not available as a verified coherent source set. The v3 output hash and test claims are therefore historical handoff claims, not a fresh local reproduction.

## 3. Confirmed integration risks

### R1 — C-07 database-owned successor conflicts with v2 repository-owned successor

In the uploaded v2 `GfmRepositories.kt`, `reviewCorrectionCase()`:
1. Updates the correction case to APPROVED.
2. In the same Room transaction, explicitly inserts a successor `BirdStatusEventEntity` using the reserved event ID.
3. Constructs the successor reason as `Approved correction case <caseId>: <reviewNote>`.

The v3 generator adds `trg_c07_approval_create_successor_event`, an AFTER UPDATE trigger that inserts the successor itself, using the immutable correction-case `NEW.reason`.

If the v3 trigger is applied while the v2 repository method remains unchanged, approval attempts to create the same reserved event twice. The second insert is expected to fail on the primary key, rolling back the transaction. This is a concrete integration incompatibility, not merely a documentation concern.

**Required resolution:** In the reconstructed v3 repository, remove the repository-side successor insert and make the database trigger the single successor-event writer. Keep the case-state update and activity/audit writes in one Room transaction. Add an integration test proving exactly one successor event is created and approval rolls back atomically on successor creation failure.

### R2 — C-07 successor reason semantics change

The v2 repository writes a derived reason containing the case ID and review note. The v3 trigger writes the original correction-case reason. The v3 exact-match trigger requires the successor reason to equal the case reason.

**Required resolution:** Adopt the immutable original correction reason as the successor event's canonical reason, and store the reviewer note only in review/audit metadata. Verify this is reflected consistently in UI, repository, SQL, and migration tests. Do not concatenate reviewer text into the canonical event reason.

### R3 — C-10 identifiers do not establish physical separation of duty

The v2 policy requires three distinct person-ID strings and an active FARM_OWNER/MANAGER approver. The repository checks that the verifier is an active member. These checks do not establish that three distinct real people acted, nor do they persist evidence that a physical count/check occurred.

The v3 handoff explicitly acknowledges this limitation.

**Required resolution:** For an offline single-operator environment, do not describe C-10 as independently verified physical separation of duty. Either:
- disable restricted reversal until an enforceable multi-person/evidence workflow exists; or
- implement explicit evidence fields and an operational workflow, while clearly stating that distinct IDs alone are not proof of distinct humans.

No C-10 security guarantee should be inferred from role labels or entered IDs.

### R4 — Migration must be non-destructive and idempotent

The v3 handoff specifies refresh of only app-owned trigger/view names, C-07 backfill, conflict detection, and foreign-key checks.

**Required resolution:** Migration tests must cover:
- a clean v2 database;
- an already partially upgraded database, if supported;
- valid approved cases with no successor event (backfill exactly once);
- an already-correct successor (leave unchanged);
- conflicting successor data (fail closed);
- unrelated/user-owned triggers and views (preserved);
- row counts and primary-key sets before/after;
- `PRAGMA foreign_key_check` returning no violations;
- migration rollback after an injected failure.

Do not use destructive fallback or `fallbackToDestructiveMigration`.


### R6 — Reported 14-test suite does not prove the complete v2→v3 migration contract

The handoff's Python test source was directly inspected. It covers fresh v3 SQL, C-07 direct-SQL approval/rejection/self-approval/rollback/immutability, replacement of one stale same-named trigger, Hatch insert/update capacity guards, C-10 role/quantity/ID checks, and v1→v2 legacy-data preflight guards.

However, the visible 14-test suite does not contain dedicated cases for:
- v2→v3 backfill of a valid APPROVED correction case whose successor event is missing;
- fail-closed behavior when a reserved successor ID already exists with conflicting fields;
- repeat-running the v2→v3 migration for idempotence;
- preservation of an unrelated/user-owned trigger and view;
- migration rollback after a failure during backfill;
- Room runtime migration parity.

The stale-trigger replacement test is useful, but it is not a substitute for these missing cases. The handoff itself states that actual Room fresh-create/migration execution was not performed.

**Required resolution:** Add these cases to the reconstructed migration test suite, and run the equivalent tests against the actual Room database on an emulator/device. Keep the 14/14 historical Python result labelled as the historical SQLite contract result only.

### R5 — Aggregate Hatch guards need update-path coverage

The v3 generator adds assignment UPDATE and outcome UPDATE guards, in addition to INSERT guards. Tests must prove that edits cannot exceed source-lot capacity or assigned quantity, and assignments require an ACTIVE/LOCKDOWN incubation cycle. INSERT-only testing is insufficient.

## 4. Safe reconstruction sequence

1. **Freeze v2 baseline:** retain the uploaded archive and its SHA-256; do not edit it in place.
2. **Recover exact v3 source:** search Dropbox and repository history for the exact v3 `GfmDatabase.kt`, `GfmEntities.kt`, `GfmRepositories.kt`, `2.json`, `3.json`, v3 SQL, and migration implementation. Verify each file against a source manifest/checksum.
3. **If exact source cannot be recovered:** create a new branch explicitly named as a reconstruction (not a recovered original), based on the uploaded v2 source. Record every reconstructed file and decision.
4. **Resolve R1/R2 before generating or applying v3 SQL:** database trigger must be the sole successor-event writer.
5. **Implement migration:** refresh only owned objects, backfill only valid missing successors, reject conflicts, preserve user data, and run foreign-key checks.
6. **Build a differential SQLite suite:** retain the existing v2 7-test baseline and add v3 tests for all cases in R1–R5. Compare expected schema object inventories and SQL hashes.
7. **Restore Room parity:** update Room entities/database version/exported schemas and verify Room-generated schema equals the intended contract.
8. **Run Android validation:** Gradle unit tests, assembleDebug, assembleAndroidTest, and actual Room fresh-create + v1→v2→v3 + v2→v3 instrumentation tests on emulator/device.
9. **Only then integrate UI:** Hatch, inventory reversal, C-07 review and audit workflows must call the verified repository APIs. Keep backup/restore and localization as separate acceptance gates.

## 5. Acceptance gates

| Gate | Pass condition |
|---|---|
| Source provenance | All production v3 files come from one verified source set or are explicitly marked reconstructed |
| SQL contract | Generator is deterministic; expected hash and object inventory reproduced |
| C-07 | Approval creates exactly one matching successor; immutable case/event rules hold; failure is atomic |
| C-10 | Claims match enforceable controls; unsupported physical verification is disabled or explicitly limited |
| Hatch | INSERT and UPDATE capacity/cycle guards pass |
| Migration | Data preserved, conflicts fail closed, foreign keys clean, unrelated objects preserved |
| Room | Exported schema and runtime database agree |
| Android | Build and migration instrumentation actually execute; source compilation alone is not sufficient |
| Product readiness | Burmese/English resources, backup/restore, accessibility, loading/empty/error states, and device UI tests pass |

## 6. Current execution boundary

- Verified local v2 SQLite suite: 7/7 PASS.
- Python syntax compilation for the v2 test file: PASS.
- Current environment has JDK 21, but no Android SDK/ADB and no cached Gradle 8.13 distribution.
- Gradle build attempt was blocked while resolving `services.gradle.org` due DNS/network failure.
- No emulator/device migration test has been run in this session.
- Main branch remains unchanged.
- No APK, signing key, release, or production deployment is claimed.

## 7. Recommendation

Proceed with exact v3 source recovery first. If the missing Room database/entities/repository/schema files cannot be recovered, create a clearly labelled reconstruction branch from the verified v2 archive and implement the migration as new work. Do not copy isolated v3 fragments into the v2 app and call the result the original v3.
