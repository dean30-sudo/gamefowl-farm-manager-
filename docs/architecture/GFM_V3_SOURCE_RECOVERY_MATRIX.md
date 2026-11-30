# GFM v3 Source Recovery Matrix

**Date:** 2026-11-30  
**Dropbox location:** `/Gamefowl Farm/GFM2.0.2/AI_Studio_Handoff/`  
**Canonical-source status:** NOT YET ESTABLISHED

## Findings from the second archive check

The parent Dropbox folder contains:
- `GFM_v2.0 (1).zip` — 192,244 bytes, SHA-256 matches the user-uploaded `GFM_v2.zip` snapshot.
- `GFM_v2.0 (2).zip` — 88,005 bytes. Dropbox text extraction of its archive index lists the same v2 source tree: Room v2 schema, `gfm_schema_v2.sql`, and no v3 SQL/schema snapshot. Its embedded evidence includes the original source hash `1141d1ec40ae00a7523179a80aa8e859728cb4d78b4d2f545edc05abd948f58e`.
- A final verification report describing the v2 repaired source and its 7/7 SQLite suite.

Neither ZIP is a complete v3 source archive.

## Dropbox v3 handoff status

The 2026-11-27 `DOCS__FINAL_TRANSFER_STATUS.md` says the intended handoff had 54 files, of which 32 of 45 planned source text files were transferred. It explicitly marks five source files `INEXACT_DO_NOT_USE` and 13 planned source files absent. It says the complete local repaired project and local handoff remained intact in the prior build environment; that environment is not available to this ChatGPT session.

### Files that must not be used from the handoff

| File | Reason |
|---|---|
| `domain/policy/GfmPolicies.kt` | Dropbox readback differs from local source |
| `feature/more/MoreScreen.kt` | Import prefix missing |
| `ui/components/GfmComponents.kt` | One-byte/content mismatch |
| `gradlew` | Truncated script |
| `gradlew.bat` | Line-ending/comment discrepancy |

Use the uploaded v2 archive copies only as v2 baseline files, not as verified v3 replacements.

### Planned source files absent from Dropbox handoff

- Room schema snapshots v2 and v3.
- SQL assets `gfm_schema_v2.sql` and `gfm_schema_v3.sql`.
- `GfmDatabase.kt`, `GfmEntities.kt`, `GfmRepositories.kt`.
- `BirdsScreen.kt`, `BreedingScreen.kt`, `HatchScreen.kt`, `HealthScreen.kt`, `HomeScreen.kt`, `InventoryScreen.kt`.

The uploaded v2 ZIP contains v2 versions of these app source files and schema v2, but it does not contain v3 versions. The missing v3 Room database implementation is particularly important because the instrumented handoff test references both `DatabaseModule.MIGRATION_1_2` and `DatabaseModule.MIGRATION_2_3`.

## Additional v3 source that was recovered/read

The following handoff files were successfully read from Dropbox:
- v3 SQL generator `tools/generate_v3_contract.py`.
- v3 `GfmPolicies.kt` readback (but it is marked INEXACT_DO_NOT_USE by the transfer manifest).
- v3 Android migration instrumentation test.
- v3 SQLite contract test script.
- v3 DAO and HomeViewModel source files.
- v3 schema/migration contract, verified test report, toolchain report, and final transfer status.

The v3 generator derives SQL from the v2 SQL asset and the trigger/view declarations in `GfmDatabase.kt`; it cannot be treated as a self-contained migration replacement. The v3 instrumentation test expects a Room v2→v3 migration that refreshes stale triggers and backfills approved C-07 successor events.

## v3 claims and test boundaries

The v3 handoff documents report:
- Room database version 3 with explicit 1→2→3 migration.
- v3 SQL: 1,130 lines, 45 triggers, 3 views.
- Python SQLite suite: 14/14.
- Gradle 8.13 debug build and Android test APK assembly successful in the prior environment.
- JVM tests: NO-SOURCE.
- Android instrumentation source compiled but did not run; no Room migration or device assertions were executed.

These are historical handoff claims. They have not been independently rerun against the v3 source in this session.

## Recovery decision

Do not label either available ZIP as v3. Do not import a mixed v2/v3 tree into the active app source.

Safe reconstruction sequence:
1. Preserve the v2 ZIP as the known complete baseline.
2. Recover the exact v3 `GfmDatabase.kt`, `GfmEntities.kt`, `GfmRepositories.kt`, and six missing screen files from a trusted complete source or prior build artifact.
3. Reconcile the v3 generator and tests against those exact source files.
4. Recreate v3 SQL and schema snapshots only after source consistency checks; compare exact expected hashes.
5. Rebuild and rerun the 14-test SQLite suite; then run Gradle compile/build.
6. Execute the Room migration tests on an Android emulator/device before accepting v3.

## Current state

**v2 baseline:** available and locally tested (7/7 SQLite checks).  
**v3 handoff documentation/tests:** partly available.  
**v3 app source:** incomplete.  
**Complete canonical v3 import:** blocked.  
**Main branch:** unchanged.
