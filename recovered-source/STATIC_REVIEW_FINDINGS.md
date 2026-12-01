# Static review findings — recovered Room v2 snapshot

**Scope:** `recovered-source/` on `recovery/gfm-v2.0.2-session-context-fix-v2`. This is the 192,244-byte Dropbox task-folder `(1)` snapshot, not the final Room v3 source. Static source inspection only; no build or runtime assertions were executed.

## Confirmed findings

### V2-F01 — C-07 successor creation is repository-owned, not database-owned

- `data/repository/GfmRepositories.kt`, `reviewCorrectionCase()` updates the correction case and then conditionally calls `birdDao.insertStatusEvent()` in the repository transaction.
- `data/local/GfmDatabase.kt` has a `BEFORE INSERT` trigger validating a correction-successor event against an already APPROVED case, but the inspected v2 source has no database trigger that creates the successor when the case transitions to APPROVED.
- Consequence: the repository path can create the successor atomically, but a direct SQL approval update can mark the case APPROVED without creating the required successor. This violates the later v3 contract recorded in `DOCS__SCHEMA_MIGRATION_CONTRACT.md`.
- Required v3 repair: DB-owned `AFTER UPDATE`/equivalent approval mechanism that inserts the exact reserved successor, with rollback on insertion failure; repository must not insert a duplicate. Test direct SQL approval, mismatch, duplicate, rejection, self-review, immutable request, and forced successor-insert rollback.

### V2-F02 — C-10 proves distinct IDs, not distinct people or physical count

- `trg_c10_reversal_validation` checks that actor, approver and verifier IDs differ and that each is an active member with the required approver role.
- `GfmBusinessRules.validateStockReversal()` similarly checks distinct IDs and approver role. No durable evidence proving three separate humans or an independently witnessed physical count is represented in the inspected reversal request entity/trigger path.
- Consequence: the app enforces ID separation, not human identity or physical stock verification. Keep the explicit product/audit limitation; do not describe C-10 as proof of three-person physical verification.
- Required v3/product work: documented physical verification evidence, who/when/how verified, immutable evidence reference or signed attestation, and a process that cannot be self-attested by the actor.

### V2-F03 — Recovered snapshot has Room database version 2 only

- `data/local/GfmDatabase.kt` declares `@Database(version = 2)` and exposes `MIGRATION_1_2` only.
- It has no v2→v3 migration in this snapshot. This is conclusive evidence that the recovered branch cannot represent the documented Room v3 final work copy.
- Do not apply a v3 schema snapshot or claim migration success against this branch without the exact v3 entities, DAO/database source, SQL asset and schema snapshots.

### V2-F04 — Session fallback hardening applied to recovered UI source

- Active-only fallback changes were applied to MainActivity, HomeViewModel, Birds, Breeding, Hatch, Health, Inventory and More. Reports no longer silently falls back to the first farm if the persisted farm is missing.
- Readback/static scans confirm no bare `staff.firstOrNull()` / `members.firstOrNull()` remains in those nine edited files and no Reports first-farm session fallback remains.
- This does not independently prove all DAO/database write paths are authorized; repository methods still require active-operator enforcement and database-level checks. The source-level static regression script is present but unexecuted.

## Historical final Room v3 evidence — not this branch

The later handoff documentation reports Room v3, 1,130 generated SQL lines, 45 triggers, 3 views, and 14/14 Python SQLite contract probes. It also reports Kotlin/Room-KSP compilation and debug APK assembly passed, while JVM tests were NO-SOURCE and Android instrumentation tests did not run. These are historical records for the separate local final work copy; they do not verify this recovered Room v2 branch.

## Required disposition

- Keep this branch and draft PR as a non-mergeable recovery/review artifact.
- Recover the exact final Room v3 source ZIP or every missing/inexact source file before attempting v3 code changes.
- Reconcile the final source archive against the claims of schema v3, migration 2→3, generated SQL, and generator script; current inventory/docs disagree on whether these artifacts are included.
- Run the actual Room migration and device instrumentation tests on the exact final v3 source before release acceptance.
