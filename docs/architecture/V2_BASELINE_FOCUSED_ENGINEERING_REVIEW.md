# GFM v2 Baseline — Focused Engineering Review

**Review date:** 2026-11-30  
**Reviewed source:** User-uploaded `GFM_v2.zip` (SHA-256 `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`)  
**Scope:** C-07 correction lifecycle, C-10 stock reversal boundary, Room/schema provenance.

## Objective

Identify high-risk correctness boundaries in the only complete source archive currently available, without treating it as the later v3 source or editing production code prematurely.

## Verified source observations

### 1. C-07 approval is repository-owned in the v2 snapshot

File: `app/src/main/kotlin/com/dean/gamefowlmanager/data/repository/GfmRepositories.kt`

The v2 `reviewCorrectionCase` method:
1. Loads the correction case and reviewer membership.
2. Applies the Kotlin C-07 policy validator.
3. Updates the correction case to APPROVED/REJECTED inside a Room transaction.
4. On approval, separately inserts a `BirdStatusEventEntity` using the reserved successor event ID.
5. Writes activity and audit log entries.

The manually inserted successor event's `reason` is constructed as `Approved correction case <caseId>: <reviewNote>`, while the original correction case has its own `reason` field. The v2 database trigger only checks that the successor ID/farm/bird belongs to an APPROVED case; it does not require all successor fields to exactly match the approved case.

**Risk:** approval and successor creation are coordinated by the repository, not owned by the database. Direct SQL approval can therefore resolve a case without creating its successor event. The repository-generated event also does not preserve the original correction reason verbatim.

### 2. The later v3 contract explicitly changes the C-07 ownership model

Dropbox v3 generator `tools/generate_v3_contract.py`:
- Tightens the successor-match trigger to compare status, reviewer, review timestamp, reason and superseded source event.
- Adds an `AFTER UPDATE OF case_state` trigger that creates the reserved successor event when the case becomes APPROVED.
- Adds request reason/request timestamp immutability and review timestamp validation.
- Requires the Kotlin trigger inventory and SQL asset inventory to match.

Dropbox v3 instrumentation source tests a direct-SQL approval/backfill path after a stale trigger is deliberately installed.

**Important missing source:** v3 `GfmRepositories.kt` was not transferred to Dropbox. Therefore we cannot verify that the v3 repository removed the v2 manual successor insert. This is a release-blocking source consistency check: retaining the old repository insert alongside the new database-owned trigger could attempt duplicate successor creation.

### 3. Room v2 versus v3 is not a cosmetic version label

The uploaded ZIP contains:
- Room `version = 2`.
- Schema snapshot `2.json`.
- SQL asset `gfm_schema_v2.sql`.
- v1→v2 migration code.

The v3 handoff claims:
- Room `version = 3`.
- Explicit 1→2→3 migration.
- v2→v3 trigger/view refresh and approved C-07 successor backfill.
- v3 schema snapshot and SQL asset.

The v3 database implementation `GfmDatabase.kt` and schema snapshot 3 are absent from the Dropbox text handoff and absent from the uploaded v2 ZIP. The exact migration code cannot currently be audited or rebuilt from verified source.

### 4. C-10 identity/evidence boundary remains unresolved

The v2 Kotlin policy `validateStockReversal` enforces three distinct identifier strings for actor, approver and verifier, and requires an active FARM_OWNER/MANAGER approver. The v3 handoff documentation itself cautions that distinct IDs do not prove three distinct real people or durable physical-count evidence.

**Decision required before claiming secure three-person separation:** either provide an enforceable identity/evidence model, or describe the current check accurately as distinct account/person IDs only. Do not claim physical verification or real-person separation based on IDs alone.

## Verification

- Uploaded v2 SQLite contract suite: PASS 7/7 in this session.
- This suite is Python SQLite verification, not Room migration or Android runtime verification.
- No Gradle build was completed in this session because Gradle bootstrap failed DNS resolution and Android SDK/ADB are absent.
- v3 14/14 and build success remain historical Dropbox handoff claims, not reruns here.

## Recommended repair order

1. Recover exact v3 `GfmDatabase.kt`, `GfmEntities.kt`, `GfmRepositories.kt`, and schema snapshot 3.
2. Verify the repository no longer inserts a C-07 successor event manually after database-owned approval-trigger creation.
3. Compare regenerated v3 SQL hash with the documented `a38ed5f7f476528dba304ce123a4f98c689b36ea9847e6c83b38bb991e8f2437`.
4. Execute direct-SQL C-07 approval, rollback, duplicate/mismatch rejection and v2→v3 backfill tests.
5. Decide C-10's actual assurance boundary and record it without overstating person/evidence verification.
6. Run actual Room migration tests on an Android emulator/device.

## Status

**Review:** complete for the uploaded v2 source.  
**Code edits:** none.  
**v3 repository/Room source verification:** blocked by missing exact files.  
**Release/security approval:** not established.
