# GFM v2.0.2 Active Root Integration Report — 2026-12-01

## Objective
Promote the verified recovered and hardened v2.0.2 source snapshot from its review subdirectory into the active Gradle project root on a new isolated integration branch. Do not merge into the default branch.

## Branches
- Source recovery: `recovery/gfm-v2.0.2-source`
- Hardening: `implementation/gfm-v2.0.2-hardening`
- Active-root integration: `integration/gfm-v2.0.2-active-root`
- Active-root integration commit: `d614cb0f147d6f8ebb29acf6a9abb487a16f8156`
- Follow-up cleanup commit removing the scaffold-only v3 migration test: `f2e9857e622c907030c3c07cf8240a4487968f53`

## Changes applied on this branch
- Copied 49 source/project files from the hardened recovered v2.0.2 snapshot into the repository root, including:
  - Root Gradle settings/build files and app Gradle configuration.
  - Kotlin app shell, six repositories, six DAO interfaces, 43 Room entities, Room database and v2 schema.
  - Home, Birds, Breeding, Hatch, Health, Inventory, More and Reports screens.
  - Room schema snapshot v2 and Android migration instrumentation test source.
  - SQLite contract tests, v1 SQL fixture, migration SQL, build instructions and environment provisioner.
  - Official Gradle 8.13.0 wrapper JAR and wrapper scripts.
- Removed nine conflicting v3 scaffold files:
  - Seven files under `app/src/main/java/` that would otherwise coexist with and conflict with the recovered Kotlin source.
  - The old v3 policy unit test.
  - The v3 SQL migration overlay asset.
- Removed the v3-only Python migration contract test from the active v2 verification directory. The separate `integration/gfm-v3-database` branch remains unchanged.
- Preserved the original recovered snapshot under `recovered-v2.0.2/` for provenance and review.
- `gradlew` is committed with executable mode `100755`.

## Structural verification
A recursive Git tree inspection confirmed:
- Root `build.gradle.kts`, `settings.gradle.kts`, and `app/build.gradle.kts` exist.
- MainActivity, Room database, entities, repositories, Hatch screen and Room schema v2 exist under the active root.
- Gradle wrapper JAR and scripts exist.
- The old `app/src/main/java/` scaffold is absent.
- The old v3 test and v3 migration SQL asset are absent.
- The Linux wrapper script has mode `100755`.
- The reconstructed manifest passed XML parsing and checks for the Hilt Application class, exported launcher Activity and MAIN action. It is not byte-for-byte verified against the original manifest.

## Build and test status
**No fresh Gradle build or APK was produced on this branch.**

Historical Dropbox build evidence from 2026-11-27 reports:
- Gradle 8.13 + OpenJDK 21.0.13.1 on Ubuntu 24.04 ARM64.
- Android Gradle Plugin 8.13.0, Kotlin/Compose 2.2.20, KSP 2.2.20-2.0.4, Hilt 2.57.2, Room 2.7.1.
- `assembleDebug`: BUILD SUCCESSFUL.
- Historical debug APK SHA-256: `1c06f20fb09ce92c1f69ec18240def145fd6160b19a6528f049120ccdb22e3aa`.
- JVM unit tests were NO-SOURCE.
- Historical SQLite suites passed 3/3 and a separate source-derived probe set passed 17/17.
- No Room instrumentation assertions or device/emulator install/run completed.

Those logs describe the repaired v2.0.2 work copy before the later C-10 fail-closed hardening patch. They do not prove that this current branch builds.

Current container limitation:
- Java 21 is installed.
- No Gradle executable, Android SDK or ADB is installed in the active runtime.
- External DNS resolution is unavailable, so the wrapper cannot download the pinned Gradle 8.13 distribution here.
- Dropbox contains environment packages and historical toolchain/build evidence, but those binary packages are not installed in this runtime.

## Remaining blockers and work
1. Obtain a build-capable environment with Gradle 8.13, Android SDK API 36 and Build Tools 36.0.0; run a clean build on this exact branch.
2. Run the full SQLite contract suite, JVM policy tests, Room fresh-create/migration instrumentation tests, and device/UI checks.
3. Verify the reconstructed Android manifest against the original APK/source when a byte-preserving manifest source is available.
4. Reconcile historical Room schema and migration evidence; do not apply the v3 overlay until schema identity and migration compatibility are proven.
5. Implement and test staged, checksummed, rollback-safe backup/restore.
6. Complete Burmese/English localization and introduce explicit Use Case boundaries after baseline build/tests pass.

## Safety
- All changes are on `integration/gfm-v2.0.2-active-root`.
- The default branch was not modified.
- No merge, release signing, deployment or publication occurred.
- No Dropbox files were changed.
