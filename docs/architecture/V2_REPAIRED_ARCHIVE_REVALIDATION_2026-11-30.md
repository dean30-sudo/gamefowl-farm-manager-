# v2.0.2 Repaired Archive Revalidation — 2026-11-30

## Objective
Re-open the two user-supplied ZIP files, independently re-run checks that are possible in the current ChatGPT execution environment, and compare the recovered v2 source with the isolated v3 reconstruction branch.

## Inputs and provenance
- `GFM_v2.0 (1).zip`: 192,244 bytes; SHA-256 `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`.
- Extracted source root: `GFM_v2.0.2_Repaired/`.
- Archive contains the Room v2 schema snapshot `app/schemas/.../2.json`, SQL asset `gfm_schema_v2.sql`, Kotlin entities/DAOs/repositories/policies, Compose feature screens, wrapper JAR/scripts, and one Android instrumentation test source.
- `GFM_v2.0 (2).zip`: 88,005 bytes; SHA-256 `09c7b5bc5ca052a207cc62aaffbf2f3c9fd04969de658af70b8216c718a67539`. This is a build-evidence bundle, not another source archive.
- Important provenance limitation: the evidence bundle records its original build input as `GFM_v2.0.zip` SHA-256 `1141d1ec40ae00a7523179a80aa8e859728cb4d78b4d2f545edc05abd948f58e`. The current repaired ZIP has a different SHA-256. The evidence bundle does not include its final source ZIP checksum sidecar, so the historical build cannot be cryptographically tied to the exact current uploaded repaired ZIP based on the supplied evidence alone.

## Current independent checks
- PASS: Re-ran `python3 verification/sqlite_contract_test.py` from the extracted source: 7/7 tests passed.
- PASS (historical evidence only): evidence bundle records Gradle configuration, Room/KSP Kotlin compile, Android instrumentation source compile, and debug APK assembly exit code 0.
- PASS (historical evidence only): evidence bundle records JVM Gradle task success, but the log explicitly marks all unit-test source tasks `NO-SOURCE`; zero JVM unit tests ran.
- NOT RUN in this environment: Gradle build. Java 21 is present, but `./gradlew --version` cannot download pinned Gradle 8.13 because DNS resolution for `services.gradle.org` fails (`UnknownHostException`).
- NOT RUN: Android device/emulator tests. Historical evidence says emulator never completed boot; connected instrumentation failed at APK installation and reported “Starting 0 tests”.
- Room DB version is 2; only `MIGRATION_1_2` is declared in the recovered source. There is no v3 schema or v2→v3 migration in this archive.
- Localization resources contain only `values/strings.xml`; the file has one string key (`app_name`). UI screens contain hard-coded English text.
- More screen shows a warning that backup/restore requires a verified encrypted package; no backup/restore workflow is implemented in this source.
- C-07 repository approval manually inserts the reserved successor status event in a Room transaction. The event reason is constructed from the case ID and review note, rather than preserving the original request reason verbatim.
- C-10 policy compares three person ID strings and checks approver role/activity; the repository records no physical-verification evidence field. Distinct IDs do not independently prove distinct humans or physical verification.
- Feeding records explicitly remain observation-only and do not deduct stock.
- Manifest declares no INTERNET permission. The historical APK inspection log nevertheless contains an aapt manifest icon-resolution error for the packaged icon reference; this needs resolution/verification before release.

## v2 vs v3 reconstruction branch
- v3 branch checked: `reconstruction/gfm-v3`, head `3955bd95cd989ec9aaab62c0f05914e51e43541b`.
- Current v3 branch contains the new app shell, localization resources, invariant policy/tests, and architecture/acceptance documents.
- Its Room entities, DAOs, database, migrations, and repositories are not yet present as implementation source; corresponding architecture directories remain placeholders.
- Therefore v2 source has valuable feature implementation and must be used as a reference/recovery input, but it must not be copied wholesale into v3 or represented as a v3 migration. The v2 database contract is version 2 and its existing C-07/C-10 behavior requires the documented corrections and acceptance tests.

## Recommended next actions
1. Keep `architecture/project-scaffold-v1` and `reconstruction/gfm-v3` isolated; do not overwrite either baseline.
2. Recover the exact v3 database/entities/repository/migration sources or reconstruct them on a separate integration branch from the verified v2 model plus the approved v3 contract.
3. Before integrating, reconcile C-07 so exactly one layer owns successor-event creation (avoid DB-trigger plus repository duplicate insertion), and preserve the original request reason/audit trail.
4. Redesign C-10 so physical verification is represented by durable evidence and distinct-person controls are not claimed stronger than the offline identity model can enforce. Fail closed where independent human verification cannot be established.
5. Implement Burmese/English localization, real encrypted backup/restore, and complete JVM/Room migration/device tests.
6. Re-run Gradle build and APK inspection in a network-enabled Android build environment, resolve icon/resource warnings, and execute instrumentation on a fully booted emulator or physical device.

## Status
Source archive re-opened and audited; SQLite contract suite independently re-run 7/7 PASS. No code was merged into the v3 branch, no release was built in the current environment, no device tests ran, no Notion records were modified, and nothing was deployed.
