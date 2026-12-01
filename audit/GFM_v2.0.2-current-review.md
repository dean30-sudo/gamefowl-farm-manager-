# GFM v2.0.2 — Current review and repair handoff

**Review date:** 2026-12-01  
**Repository:** `dean30-sudo/gamefowl-farm-manager-`  
**Isolated review branch:** `audit/gfm-2.0.2-session-context-review`  
**Status:** review artifact committed; production source patch is NOT applied or build-verified.

## Objective

Preserve the original GFM source while identifying recoverable project evidence, documenting verified limitations, and preparing a narrowly scoped session/farm-context safety patch.

## Verified source-of-truth observations

1. The GitHub repository's `main` README explicitly states that Android source has not yet been imported. The repository is therefore not currently the buildable source of record.
2. Dropbox `/Gamefowl Farm/GFM2.0.2/AI_Studio_Handoff/DOCS__FINAL_TRANSFER_STATUS.md` reports 32 of 45 planned source text files present, 13 missing, and five inexact files that must not be used as production source.
3. The handoff manifest marks `HomeViewModel.kt` as `READBACK_VERIFIED`. `MainActivity.kt` and `ReportsScreen.kt` are `SIZE_MATCH_ONLY`; their fetched text is review evidence but not cryptographic content verification.
4. `GfmPolicies.kt`, `MoreScreen.kt`, `GfmComponents.kt`, `gradlew`, and `gradlew.bat` are marked `INEXACT_DO_NOT_USE`.
5. Missing planned source includes `GfmDatabase.kt`, `GfmEntities.kt`, `GfmRepositories.kt`, six major feature screens, two Room schema snapshots, and two SQL contract assets.
6. There are at least two separately documented repaired-build outputs and they must not be conflated: the AI Studio handoff report records a 19,150,940-byte debug APK with SHA-256 `bd959f735a1e830a97f5b9c96e8cc8f383d1df9a0a819c5b76161e762d4a6953`; the separate `/Gamefowl Farm/build-output/` report records a 19,456,401-byte debug APK with SHA-256 `1c06f20fb09ce92c1f69ec18240def145fd6160b19a6528f049120ccdb22e3aa`. Their workspaces, source provenance, and test runs differ; neither artifact is present in the current workspace for independent re-hashing.
7. The later build evidence reports Gradle 8.13, JDK 21.0.13.1, AGP 8.13.0, Kotlin 2.2.20, Room 2.7.1, API 36, successful debug compilation/package, `testDebugUnitTest NO-SOURCE`, and no emulator/device test.
8. Database evidence is internally inconsistent across workspaces: one report records 14/14 Python SQLite contract tests; another records 3/3 baseline plus 17/17 extended SQLite probes. Both are SQLite-only, not Room instrumentation or Android runtime migration tests. The 17-test log explicitly names `test_direct_sql_approval_can_omit_successor_but_status_mismatch_is_blocked`, while the 14-test report claims direct-SQL approval creates the exact successor. This C-07 guarantee therefore remains disputed and must be tested against the exact v3 SQL and Room trigger installer before acceptance.
9. Documented residual issues include C-10 lacking physical-evidence fields, aggregate incubation API/UI wiring differences between reports, old-trigger refresh on existing installs, incomplete localization/accessibility/backup-restore, release signing, and device testing. Some of these are inconsistent between separate report sets and require source-level reconciliation.

## Candidate defect and isolated patch

The task-folder Room v2 snapshot contains bare `staff.firstOrNull()` fallbacks in MainActivity, HomeViewModel, BirdsScreen, BreedingScreen, HatchScreen, HealthScreen, and InventoryScreen; MoreScreen resolves an active owner but had no active non-owner fallback. These can select an inactive staff member or leave a stale operator unresolved. ReportsScreen falls back to `farms.firstOrNull()` when the session farm is missing, potentially showing another farm's reports.

The patch artifact in `audit/patches/gfm-v2.0.2-session-farm-context.patch` documents the session/farm hardening. The complete isolated source repair has been applied to nine Kotlin files on branch `recovery/gfm-v2.0.2-session-context-fix-v2`.

**Important:** This is not a patch against the final Room v3 source of record. It was applied to the task-folder (1) Room v2 snapshot, after recovering the exact Kotlin text from that ZIP. The recovered source branch is still missing the original AndroidManifest XML and binary Gradle wrapper JAR and has not been built. Reconcile the three changes against the exact final Room v3 files before merging.

## Evidence conflicts that must be reconciled\n\n- **Source snapshots:** `/Gamefowl Farm/GFM_v2.0.zip` is recorded as a 129,700-byte historical input (SHA-256 `1141d1...`); `/Gamefowl Farm/GFM2.0.2/GFM_v2.0 (1).zip` is a different 192,244-byte task snapshot with 11 changed shared files and 7 additional files. Do not substitute one for the other.\n- **APK artifacts:** the two repaired APK outputs listed above differ in size and SHA-256 and are not available locally for independent comparison.\n- **C-07:** 14/14 and 17/17 SQLite reports disagree on whether direct SQL approval can omit the reserved successor event. The 17-test log explicitly documents that omission as possible.\n- **Hatch wiring:** the repair verification describes aggregate Hatch as end-to-end UI→VM→repository→DAO/database, while another post-audit delta says aggregate assignment/outcome APIs are not reachable from Hatch UI. This must be checked against the exact screen and navigation source.\n- **Room migration:** source-derived SQLite tests do not prove actual Room migration behavior, regardless of passing counts.\n\n## Test plan required before merge

- Unit tests for active-session retention, inactive session rejection, active owner fallback, active non-owner fallback, and no-active-staff state.
- Farm-isolation test: missing/deleted session farm yields no report data; it must not select another farm.
- Flow regression tests for switching farms while staff records update.
- Room/database permission tests ensuring writes reject inactive actors.
- Compile and assemble debug using the pinned Gradle 8.13 wrapper.
- Run actual Room migration tests and Android instrumentation on an available emulator/device.
- Re-run SQLite contract suite and compare schema/trigger assets with Kotlin migration/trigger installer.
- Verify APK metadata and SHA-256 for the exact resulting artifact.

## Remaining blockers

- The task-folder `(1)` archive was text-recovered into `recovery/gfm-v2.0.2-archive-snapshot` (46 text files restored). It is an older Room v2 snapshot, not the later final Room v3 source of record. The original AndroidManifest XML and Gradle wrapper JAR were not recovered byte-for-byte; the session-fix branch adds a clearly labelled minimal manifest reconstruction from compiled APK evidence, not an exact source recovery.
- The later handoff still reports 13 planned source files absent from its individual-file transfer; the older archive supplies baseline versions of many, but not the final Room v3 versions.
- Dropbox text extraction can recover readable archive members, but not a byte-preserving ZIP/APK binary artifact. Do not treat text-extracted archive content as cryptographically verified source.
- The current container has JDK 21 but no Gradle executable, no Android SDK, and no populated build workspace. No local build can run here.
- No emulator/device is available for runtime testing.
- No production signing key was provided; do not create or request one.

## Actions completed in this review

- Re-listed the Dropbox project, environment, build-output, and GFM2.0.2 folders.
- Re-read the later build/toolchain/test reports and delivery corrections.
- Re-read the source transfer manifest and transfer status.
- Re-checked the GitHub main README and recent commit history.
- Created the audit branch and committed a review report plus a corrected-path patch artifact.
- Recovered 46 text files from the task-folder archive into a separate snapshot branch; preserved the archive's provenance and explicitly excluded the unrecoverable AndroidManifest XML and binary Gradle wrapper JAR.
- Created a separate session-context-fix branch from that snapshot and applied active-only session resolution to eight operator/session files plus the Reports farm fallback fix (nine Kotlin files total). Added a static regression script and a clearly labelled minimal AndroidManifest reconstruction. Read-back checks confirm no bare inactive-staff fallback or Reports first-farm fallback remains in those nine files.
- No `main` branch, Dropbox original, or Notion record was modified. The repaired snapshot branch has not been built or runtime-tested.

## Release decision

**NOT APPROVED for final release.** Historical debug build evidence exists, but current source recovery, exact-source repair integration, Room/device runtime testing, and final APK re-verification are still required.
