# Session context and farm isolation repair — recovered GFM v2.0.2

**Base:** `implementation/gfm-v2.0.2-hardening`  
**Repair branch:** `fix/gfm-v2.0.2-active-session-context`  
**Source root:** `recovered-v2.0.2/`  
**Status:** source edits committed; static readback passed. CI build is pending. This remains Room v2, not the incomplete Room v3 scaffold.

## Source provenance

The base branch contains the 47-file text-recovered GFM v2.0.2 source snapshot. The hardening branch already includes the observation-only feeding UI correction, C-10 fail-closed policy/repository/UI/SQLite triggers, an official Gradle 8.13.0 wrapper JAR, executable `gradlew`, and a clearly labelled reconstructed AndroidManifest. The wrapper JAR's Git blob SHA is recorded as `9bbc975c742b298b441bfb90dbc124400a3751b9`, matching the upstream Gradle v8.13.0 blob. The manifest is not byte-identical to the original and must not be represented as exact recovery.

## Changes applied

1. `MainActivity.kt`: stale or inactive persisted operators now resolve only to an active owner or another active staff member. The shell display also uses active staff only.
2. `HomeViewModel.kt`: operator resolution is active-only; farm switching no longer falls back to an inactive staff member.
3. `BirdsScreen.kt`, `BreedingScreen.kt`, `HatchScreen.kt`, `HealthScreen.kt`, and `InventoryScreen.kt`: session/operator resolution no longer falls back to an inactive staff record.
4. `MoreScreen.kt`: if the selected operator is inactive, fallback now includes any active member after the active-owner preference.
5. `ReportsScreen.kt`: if the session farm is missing, Reports no longer silently switches to the first farm.

## Static verification

- Re-read all nine edited Kotlin files from this branch.
- Confirmed zero bare `staff.firstOrNull()` or `members.firstOrNull()` fallbacks remain in those files.
- Confirmed zero Reports fallback expressions that switch to `farms.firstOrNull()` remain.
- Added `verification/recovered_v2_safety_guards_test.py`, which checks these session/farm rules plus the C-10 fail-closed and observation-only feeding UI contract.
- The static script has not yet been executed locally; GitHub Actions is configured to run it.

## Existing hardening preserved

- Feeding remains an observation record and does not deduct stock; UI copy now says “Log Feeding Observation” and “Record Feeding Observation”.
- C-10 reversal is disabled across UI, repository, domain policy and SQLite triggers until distinct human identities and durable physical verification can be enforced. Historical reversal records are preserved.
- C-07 remains the Room v2 repository-owned successor workflow in this baseline. It is not the later v3 database-owned successor design; do not mix the v3 migration overlay into this branch.

## Verification workflow

`.github/workflows/gfm-v2-recovered-build.yml` runs the new source guard, the recovered v2 SQLite contract suite, and a Gradle 8.13 clean debug/test-source build on GitHub Actions. It uploads the debug APK only if the build succeeds. A successful assemble or compiled instrumentation source does not equal device migration/runtime acceptance.

## Remaining blockers

- Room DB is version 2; there is no v2→v3 migration in this source baseline.
- The original AndroidManifest bytes are not recovered; the manifest is reconstructed.
- Actual Room fresh-create/migration and Android instrumentation assertions have not run on a device/emulator.
- JVM test source coverage remains absent in the original project unless the current CI reveals otherwise.
- Burmese localization, validated encrypted backup/restore, accessibility and full product acceptance remain outstanding.
- No release signing key or production release artifact is included.

## Safety boundary

This branch is isolated from `main`, from the v3 scaffold, and from the original Dropbox files. It is a hardened v2 recovery branch for build and review, not a final release or a claim that the full v3 task is complete.