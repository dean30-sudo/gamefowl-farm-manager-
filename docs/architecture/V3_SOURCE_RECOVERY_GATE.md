# GFM V3 Source Recovery Gate

**Status:** BLOCKED — source recovery is incomplete  
**Reviewed:** 2026-11-30  
**Working branch:** `reconstruction/gfm-v3`  
**Baseline:** `architecture/project-scaffold-v1`  
**Main branch:** unchanged

## Objective

Recover an authoritative, reproducible GFM v3 source tree before changing Room schema, repositories, or production feature code. This gate prevents an unverified mixture of v2 and v3 files from becoming the new source of truth.

## Verified evidence

The Dropbox handoff at `/Gamefowl Farm/GFM2.0.2/AI_Studio_Handoff/` declares 32 of 45 planned source text files transferred. Its final transfer status and verified manifest identify:

- 27 files with size-only verification;
- 2 files with readback SHA-256 verification;
- 5 files explicitly marked `INEXACT_DO_NOT_USE`;
- 13 planned source files absent.

The handoff's v3 contract claims Room database version 3, SQL contract SHA-256 `a38ed5f7f476528dba304ce123a4f98c689b36ea9847e6c83b38bb991e8f2437`, 1,130 SQL lines, 45 triggers, 3 views, and 14/14 Python SQLite contract tests. These are historical handoff claims, not tests rerun in this branch.

### Missing source files

1. `app/schemas/com.dean.gamefowlmanager.data.local.GfmDatabase/2.json`
2. `app/schemas/com.dean.gamefowlmanager.data.local.GfmDatabase/3.json`
3. `app/src/main/assets/gfm_schema_v2.sql`
4. `app/src/main/assets/gfm_schema_v3.sql`
5. `GfmDatabase.kt`
6. `GfmEntities.kt`
7. `GfmRepositories.kt`
8. `BirdsScreen.kt`
9. `BreedingScreen.kt`
10. `HatchScreen.kt`
11. `HealthScreen.kt`
12. `HomeScreen.kt`
13. `InventoryScreen.kt`

### Inexact files — do not use as source of record

- `GfmPolicies.kt` — Dropbox readback content differs from the local source.
- `MoreScreen.kt` — import prefix missing.
- `GfmComponents.kt` — one-byte/content mismatch.
- `gradlew` — truncated.
- `gradlew.bat` — line-ending/comment discrepancy.

The manifest reports size-only checks for most remaining Kotlin/configuration files. Matching size is not proof of byte identity. Two files had readback hash verification: `HomeViewModel.kt` and `app/build.gradle.kts`.

## Engineering constraints

- Do not claim the historical v3 APK or Gradle build has been reproduced in this branch.
- Do not copy v2 Room entities/database/repositories into a v3 tree and label them v3.
- Do not combine the v2 uploaded archive with the v3 contract as though they were one verified release.
- Preserve v2 as a separate baseline.
- Do not create a destructive migration or use Room destructive fallback.
- The v3 contract explicitly requires the database to create the C-07 successor event; repository code must not create a duplicate.
- C-10 identifier separation is not proof of separate humans or physical verification. Restricted reversal must fail closed unless enforceable evidence and authorization exist.
- No production signing keys, credentials, or secrets belong in the repository.

## Recovery actions

1. Obtain the original complete repaired project archive or a byte-preserving export of all 45 source files from the original local build environment.
2. Verify the archive SHA-256 and inventory before extraction.
3. Compare every recovered file against the Dropbox manifest SHA-256 where available.
4. Recover both Room schema snapshots, both SQL assets, database/entities/repositories, and the six missing screens.
5. Recover the Gradle wrapper JAR and exact wrapper scripts; verify Gradle distribution URL/checksum.
6. Run a source-level diff between v2 and v3; identify every schema, DAO, repository, policy, UI and dependency change.
7. Only then begin Room migration reconstruction and build verification.

## Current branch action

This branch is an isolated reconstruction workspace created from `architecture/project-scaffold-v1`. This document records the source gate; it does not claim the missing source has been recovered or the app has been built.
