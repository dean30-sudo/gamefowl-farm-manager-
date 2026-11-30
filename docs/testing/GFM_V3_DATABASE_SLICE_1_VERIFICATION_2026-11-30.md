# GFM v3 Database Slice 1 — Verification Record

Date: 2026-11-30

## Objective
Record the checks actually executed for the isolated v3 database migration slice and distinguish them from historical v2 build evidence.

## Actions completed
- Created branch `integration/gfm-v3-database` from `reconstruction/gfm-v3`.
- Added `GfmMigrations.MIGRATION_2_3` source.
- Added SQL overlay `gfm_schema_v3_migration_2_3.sql`.
- Added `verification/gfm_v3_migration_contract_test.py`.
- Added the architecture note `GFM_V3_DATABASE_RECONSTRUCTION_SLICE_1.md`.
- Left `main`, `architecture/project-scaffold-v1`, and `reconstruction/gfm-v3` unchanged.

## Independent tests run in current environment
| Test | Result | Evidence |
|---|---:|---|
| Repaired v2 SQLite contract suite | PASS 7/7 | `python3 verification/sqlite_contract_test.py` |
| v3 overlay smoke checks | PASS 5/5 | In-memory SQLite run covering C-07 approval, rejection, pre-approval successor guard, C-10 request rejection, C-10 inbound rejection, and append-only event protection |
| Python syntax check of v2 verification source | PASS | Previously verified source; v3 script still needs a direct local run from the checked-out branch |
| Room/KSP compile of v3 branch | NOT RUN | Gradle 8.13 distribution unavailable in current environment |
| Android instrumentation / emulator | NOT RUN | No Android SDK/emulator configured in current environment |

## Current environment blocker
Running `bash gradlew --no-daemon --version` from the recovered v2 project attempts to download Gradle 8.13 and fails with:
`java.net.UnknownHostException: services.gradle.org`.
The wrapper script is not executable in the uploaded ZIP, so it was invoked through `bash`. No APK was built in this session.

## Historical v2 evidence bundle — independently inspected
- Evidence bundle SHA-256: `09c7b5bc5ca052a207cc62aaffbf2f3c9fd04969de658af70b8216c718a67539`.
- It records Gradle 8.13, JDK 21.0.13.1, Android SDK Platform 36, Build Tools 36.0.0, and Platform Tools 37.0.3.
- Historical `testDebugUnitTest` ended `BUILD SUCCESSFUL`, but all JVM unit-test source tasks were `NO-SOURCE`; no JVM tests ran.
- Historical `connectedDebugAndroidTest` failed. Log says `Starting 0 tests`; installation failed because the emulator was still booting / package service returned Broken pipe.
- APK inspection recorded an AndroidManifest `android:icon` resource-resolution error.
- Historical source checksum is for `GFM_v2.0.zip` (`1141d1ec40ae00a7523179a80aa8e859728cb4d78b4d2f545edc05abd948f58e`), not the uploaded repaired ZIP (`2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`). Therefore the historical APK build cannot be claimed as proof that the exact currently uploaded archive produced that APK.

## Important implementation boundary
The migration source and SQL overlay are committed but not yet wired to a concrete Room `@Database(version = 3)` because the reconstruction branch does not yet contain the complete v2 entity/DAO/repository graph and Room v2 schema identity snapshot. The existing v2 repository manually inserts the C-07 successor event and must be adapted before this migration is enabled. No claim is made that Room/KSP accepts this migration yet.

## Outstanding work
1. Port the complete v2 entity/DAO model into v3 with exact provenance and preserve the generated v2 Room schema identity.
2. Update the C-07 repository to update the case only; let the v3 database trigger create the single successor event.
3. Disable the C-10 reversal UI and repository entry point in v3, with a clear unavailable explanation.
4. Generate Room schema v3 via KSP and validate 2→3 migration using Room MigrationTestHelper against a real v2 schema snapshot.
5. Add JVM tests for domain invariants and run all tests.
6. Build debug APK, fix launcher icon/resource errors, and run emulator/device tests after Android SDK and Gradle become available.

## Status
This is an isolated, tested SQLite contract slice, not a complete GFM v3 database integration, Android build, or release.
