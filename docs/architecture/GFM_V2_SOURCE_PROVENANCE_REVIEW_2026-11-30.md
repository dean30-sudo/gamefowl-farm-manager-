# GFM v2 Source Provenance and Dropbox Transfer Review — 2026-11-30

## Objective
Reconcile the current GitHub integration branch with the repaired v2.0.2 source and its Dropbox handoff artifacts before attempting source recovery or implementation.

## Verified Dropbox locations
- Source archive folder: `/Gamefowl Farm/GFM2.0.2/`
- Text handoff folder: `/Gamefowl Farm/GFM2.0.2/AI_Studio_Handoff/`
- Both ZIP files are present in the source folder:
  - `GFM_v2.0 (1).zip` — 192,244 bytes
  - `GFM_v2.0 (2).zip` — 88,005 bytes
- The archive bytes were not extracted or independently hashed in this audit runtime. The checksums below are read from the Dropbox checksum sidecar, not recomputed from the ZIP bytes here.

## Recorded checksums
Dropbox `SHA256SUMS.txt` records:
- `GFM_v2.0.2_Repaired_source.zip`: `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`
- `GFM_v2.0.2_build_evidence.zip`: `09c7b5bc5ca052a207cc62aaffbf2f3c9fd04969de658af70b8216c718a67539`
- `GFM_v2.0.2_debug.apk`: `2faa4fdcebfc9d0f370f8d4abd108f27d394578ff3643d73dba4212f2eec236d`

The later AI Studio handoff sidecar records a separately rebuilt debug APK:
- SHA-256: `bd959f735a1e830a97f5b9c96e8cc8f383d1df9a0a819c5b76161e762d4a6953`
- Size: 19,150,940 bytes
- Package: `com.dean.gamefowlmanager.debug`
- Version: `2.0.2-debug`
- Debug-signed, not a release artifact.
- The APK binary itself is explicitly absent from the Dropbox handoff folder.

The supplied root APK and rebuilt APK have different debug signer certificate SHA-256 values; they are not normally update-compatible. Do not confuse either debug APK with a release build.

## Verification evidence reconciled
The later `DOCS__VERIFIED_TEST_REPORT.md` and `DOCS__FINAL_TRANSFER_STATUS.md` report:
- Gradle 8.13 debug build and Android test APK assembly: PASS.
- Room/KSP production Kotlin compile: PASS.
- Android instrumentation source compile: PASS, but no device was attached and no assertions ran.
- JVM unit tests: NO-SOURCE (zero JVM assertions).
- Python SQLite contract suite: PASS 14/14; SQLite-only, not Room runtime tests.
- Actual Room fresh-create/migration, Android device runtime, accessibility, Burmese localization, backup/restore and physical-person separation evidence remain unverified.
These are historical reports from the separate repaired v2 work copy, not evidence that the current GitHub integration branch builds or contains that source.

An earlier `Repair_verification_report_—_GFM_v2.0.md` reports an earlier repair snapshot as NOT READY and says no Android build/APK was produced at that earlier point. The later final report describes subsequent work and should be treated as a later evidence snapshot, not silently merged with the earlier state.

## Dropbox text handoff integrity — critical
`DOCS__FINAL_TRANSFER_STATUS.md` records 32 of 45 planned source text files transferred, 13 missing, and 5 created files marked INEXACT_DO_NOT_USE. The verified manifest identifies these missing critical files:
- `GfmDatabase.kt`
- `GfmEntities.kt`
- `GfmRepositories.kt`
- Room schema snapshots v2 and v3
- `gfm_schema_v2.sql` and `gfm_schema_v3.sql`
- `BirdsScreen.kt`, `BreedingScreen.kt`, `HatchScreen.kt`, `HealthScreen.kt`, `HomeScreen.kt`, `InventoryScreen.kt`

Five inexact transferred source files include:
- `GfmPolicies.kt`
- `MoreScreen.kt`
- `GfmComponents.kt`
- `gradlew`
- `gradlew.bat`

Therefore the Dropbox text handoff is **not a complete or safe source-of-truth package**. Do not reconstruct the application by blindly concatenating those files or by using the five inexact files.

## Reconciliation with current GitHub branch
The current `integration/gfm-v3-database` branch has a minimal Compose shell and an isolated migration proposal, but it does not contain the canonical v2 Room graph, v2/v3 schema snapshots, or full feature screens. The current branch is not the same source snapshot as the repaired v2 build report.

## Decision
**Source recovery is BLOCKED pending a complete, byte-verified source package.**

Safe next route:
1. Obtain the complete repaired v2 source archive or the original local delivery directory from its owner/agent.
2. Transfer binary source archive through a byte-preserving mechanism; do not rely on the incomplete text-only Dropbox manifest.
3. Recompute SHA-256 locally and compare to the approved source checksum.
4. Extract into an isolated workspace and inventory every file.
5. Compare canonical Room entities/DAOs/repositories/schema snapshots with the v3 integration branch.
6. Only then plan a source port on a new dedicated branch; do not overwrite the default branch or silently mix source histories.

## Actions completed in this review
- Listed the Dropbox v2.0.2 source folder and handoff folder.
- Read the source inventory, final transfer status, verified transfer manifest, architecture/navigation contract, schema migration contract, verification report, Gradle build log, APK metadata, and checksum sidecars.
- Did not modify, move, delete, restore, or share any Dropbox files.
- Did not import any Dropbox source text into the GitHub app source.
- No source code, database, Gradle, or Android resource files were changed.

## Status
Audit and provenance review are documented. Full source recovery, integration, Room migration tests, complete feature implementation, backup/restore, and device verification remain outstanding.
