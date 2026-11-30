# Uploaded Source Archive Audit — GFM v2.0.2

**Audit date:** 2026-11-30  
**Uploaded archive:** `GFM_v2.zip`  
**SHA-256:** `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`  
**Extracted root:** `GFM_v2.0.2_Repaired/`

## 1. Archive integrity and inventory

- ZIP central directory and CRC integrity check: PASS.
- Extracted files: 48.
- Total extracted file bytes: 835,361.
- The archive contains the actual Android Kotlin/Compose source, Room database/entities/DAOs, repositories, feature screens, Gradle build files, wrapper JAR/scripts, one Room schema export, migration test source, and SQLite verification suite.
- This is a useful source snapshot and resolves the earlier blocker that the Dropbox text handoff omitted key source files.

## 2. Important provenance/version discrepancy

The uploaded ZIP is not byte-for-byte the same deliverable described by the later Dropbox handoff status dated 2026-11-27.

The ZIP's own README and `REPAIR_VERIFICATION.md` report:
- SQLite contract suite: 7/7.
- Room schema version: 2.
- Room migration tested in source: v1→v2.
- Instrumentation sources compiled, but emulator did not boot and no Android assertions ran.
- JVM unit tests: NO-SOURCE.
- Debug APK size: 19,141,018 bytes; SHA-256 `2faa4fdcebfc9d0f370f8d4abd108f27d394578ff3643d73dba4212f2eec236d`.

The later Dropbox handoff report separately describes a subsequent v3 database contract, 14/14 SQLite probes, 45 triggers, three views, and a different APK hash/size. Those later claims are not represented by this uploaded ZIP: the archive contains only `app/schemas/.../2.json` and `app/src/main/assets/gfm_schema_v2.sql`; it does not contain a v3 schema export or v3 SQL asset. Do not mix the later v3 evidence with this v2 archive.

## 3. Local verification performed on the uploaded archive

| Check | Result |
|---|---|
| ZIP integrity / extraction | PASS |
| File inventory | 48 files, 835,361 bytes |
| `python3 verification/sqlite_contract_test.py` | PASS, 7/7 |
| Gradle wrapper JAR and scripts present | PASS |
| Gradle build in this current execution environment | BLOCKED before Gradle configuration: DNS resolution for `services.gradle.org` failed |
| Android SDK / ADB available in this environment | NOT AVAILABLE |
| Android device/runtime tests | NOT RUN |

The current environment has OpenJDK 21.0.12.1, but no configured Android SDK/ADB. The attempted wrapper build could not download Gradle 8.13 because `services.gradle.org` did not resolve. This is an environment/network limitation, not a source compile result.

## 4. Source-level risks carried forward

The archive's own verification report marks the following as incomplete or unverified:
- Fresh Room database creation and actual Room v1→v2 migration/rollback were not executed on Android.
- Zero JVM unit tests exist; instrumentation tests compiled but did not run.
- Burmese localization and language selection are incomplete; significant UI text remains hardcoded.
- Backup/restore validation is incomplete.
- Runtime UI, accessibility, loading/empty/error states, and visual device checks remain unverified.
- Some C-07/C-10 acceptance and evidence workflows remain incomplete.
- Debug APK is not a production release; no release signing credentials are included.

## 5. Import recommendation

Treat this uploaded ZIP as a verified, preserved **v2.0.2 source snapshot**, not automatically as the final GFM V1 baseline. Keep the existing scaffold branch intact. Before importing into the V1 branch:
1. Compare this ZIP against the later v3 handoff described in Dropbox.
2. Establish which source revision is authoritative for V1 and reconcile the v2/v3 schema discrepancy explicitly.
3. Review all source against approved V1 scope and C-07/C-10 requirements.
4. Only then import a complete, checksum-verified source tree and run a reproducible build with Android SDK available.

## Current outcome

**The uploaded archive is intact and its 7 SQLite contract tests pass.** The previous missing-source blocker is resolved for this v2 snapshot. The final baseline selection/import is still gated by the documented v2-versus-v3 discrepancy; no Android build is claimed from this environment.
