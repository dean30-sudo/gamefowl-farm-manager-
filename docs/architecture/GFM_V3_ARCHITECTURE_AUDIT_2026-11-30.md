# GFM v3 Architecture Audit — 2026-11-30

## Objective
Inspect the current `integration/gfm-v3-database` source and recorded verification evidence before proposing implementation changes.

## Audit baseline
- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Branch: `integration/gfm-v3-database`
- Verified branch head at audit time: `1ae6d9dd1b8e8587b45a153813d5c273bade7527`
- Scope: Gradle configuration, Android manifest, app entry point, UI shell, navigation/DI directories, domain policy, local data directory, resources/localization, tests, database migration slice, and existing verification records.
- This document records a read-only audit. No application source files were changed by the audit.

## Executive result
**NOT READY for feature implementation or Google AI Studio handoff.** The branch is currently an Android Compose scaffold plus one isolated domain-policy slice and an unregistered Room migration proposal. It does not yet contain the canonical Room database model or a functional persistence-backed feature architecture.

## Verified findings

### 1. Application and build configuration
- Android application plugin 8.13.0; Kotlin/Compose 2.2.20; compileSdk 36; minSdk 26; targetSdk 36.
- Namespace/applicationId: `com.dean.gamefowlmanager`; versionCode 1; versionName 1.0.0.
- Compose, Navigation Compose, Hilt, Room 2.7.1, KSP and coroutine dependencies are declared.
- The app manifest has a launcher activity and localeConfig. `android:allowBackup="false"` is set. No INTERNET permission is declared, consistent with an offline-first direction.
- No Gradle wrapper files or version catalog were found at the inspected paths; confirm the complete root tree before relying on wrapper-based builds.

### 2. UI and navigation
- `MainActivity` renders `GfmApp()` inside `GfmTheme`.
- `GfmApp.kt` owns a local `rememberSaveable` selected-tab string and uses a hand-written bottom navigation list.
- Birds, Breeding and Hatch currently render empty placeholder screens. Home metrics are placeholders ("—").
- More screen rows are display-only Cards; no navigation/action handlers are wired for the listed features.
- No ViewModel/state-holder integration was found in the inspected UI shell. There is no evidence of UI -> ViewModel -> use case -> repository -> DAO wiring.
- Navigation and DI package directories contain only `.gitkeep`.

### 3. Domain and business rules
- One pure Kotlin policy file exists: `GfmV1InvariantRules.kt`.
- It contains useful validation for hatch assignment/outcomes, derived stock balance, stock movement and restricted reversal authorization.
- These are standalone functions/data classes, not integrated use cases, repositories, transactions or database constraints.
- A single unit-test file exists for this policy package. No domain feature modules or broader use-case tests were found in the inspected tree.

### 4. Database and persistence
- `data/local` contains only the `migration` directory in the inspected branch; no Room `@Database`, entities, DAOs, type converters, database provider, or repositories were found at the expected canonical paths.
- The Room 2.7.1 dependency is declared but no actual Room database registration/provider was found.
- `GfmMigrations.MIGRATION_2_3` exists as a migration source file, but it is not registered with a concrete `@Database(version = 3)` provider.
- The v3 SQL file is an overlay only. No canonical v2 schema snapshot or v3 exported Room schema is present in the inspected app assets/schema paths.
- The migration architecture note explicitly states the full entity/DAO/repository graph and Room schema identity are outstanding, and the existing v2 repository's manual C-07 successor insert must be removed before enabling the trigger.

### 5. Localization
- English and Burmese `strings.xml` files are present and contain matching keys for the current shell.
- `values/strings.xml` and `values-en/strings.xml` currently have identical English content.
- This proves only shell-level localization coverage; feature screens, validation, database-derived labels and future workflows have not been audited because they are not implemented.

### 6. Tests and verification evidence
- One Kotlin unit-test source file is present for `GfmV1InvariantRules`.
- A Python SQLite migration contract harness is committed for the isolated migration overlay.
- The recorded evidence reports the repaired v2 SQLite contract suite PASS 7/7, the v3 overlay smoke PASS 5/5, full-v2-schema overlay checks PASS, and C-07 preflight checks PASS.
- The same evidence explicitly marks actual Room/KSP compilation and Android instrumentation/emulator tests NOT RUN because Gradle 8.13 could not be downloaded (`UnknownHostException: services.gradle.org`) and no Android SDK/emulator was configured.
- No current-branch APK build or device test is evidenced. Historical build evidence is checksum-mismatched to the repaired source archive and cannot establish that this branch builds.

## Findings by severity

| Severity | Finding | Consequence |
|---|---|---|
| BLOCKER | Canonical Room entities, DAOs, database provider and repositories absent | No persistent application workflows; migration cannot be safely enabled |
| BLOCKER | v2 Room schema snapshot / v3 exported schema absent | Room identity and migration validation unavailable |
| BLOCKER | No feature ViewModels/use cases/repository wiring | UI is a shell, not an operational farm manager |
| HIGH | Migration 2→3 is unregistered and depends on missing exact v2 schema | Enabling it now risks schema mismatch or data loss |
| HIGH | Feature tabs and More items are placeholders/display-only | User actions cannot complete farm workflows |
| HIGH | No real Room migration or Android instrumentation evidence | Runtime behavior and data safety are unverified |
| HIGH | Backup/Restore workflow absent from current shell | User data export/recovery requirement is unmet |
| MEDIUM | DI and navigation package directories are empty placeholders | Declared Hilt/Navigation dependencies are not yet used as an architecture |
| MEDIUM | Localization is verified only for shell strings | Full Burmese/English coverage remains unproven |
| MEDIUM | Build wrapper and launcher resource paths need full-tree verification | Reproducible build/release readiness is uncertain |

## Recommended implementation order

1. **Source provenance and recovery gate**
   - Recover the exact approved repaired v2 source and its SHA-256.
   - Inventory all source files and compare with the v3 branch.
   - Do not mix reconstructed or historical sources unless provenance and schema identity are reconciled.

2. **Canonical persistence foundation**
   - Port the exact v2 Room entities, DAOs, converters, database provider, repositories and exported v2 schema.
   - Preserve table/column/index/foreign-key/trigger identity and stable persisted enum keys.
   - Add schema snapshots to version control.

3. **Room v3 migration integration**
   - Resolve the C-07 duplicate-successor behavior by removing the v2 repository's manual insert in the v3 implementation.
   - Register migration 2→3 only after the exact v2 schema is integrated.
   - Generate v3 schema through KSP and run Room MigrationTestHelper from the real v2 snapshot.
   - Keep C-10 reversal disabled until independently verifiable separation of duties is genuinely enforceable.

4. **Domain/use-case integration**
   - Build feature-focused use cases and repository interfaces around the approved invariants.
   - Enforce multi-table writes transactionally and prevent concurrent hatch over-allocation.
   - Add unit tests for all invariants and failure/rollback paths.

5. **DI and UI vertical slices**
   - Add Hilt modules/providers and ViewModels/state holders.
   - Wire Home, Birds, Breeding and Hatch to real persisted data.
   - Implement More features in approved scope; Reports remain read-only.
   - Add loading, empty, content, error and form-validation states.

6. **Localization, backup and quality**
   - Audit every user-facing string in Burmese and English.
   - Implement staged, validated, rollback-safe backup/restore including attachments and checksums.
   - Add Room migration, repository, ViewModel and Compose UI tests.
   - Run clean Gradle build, unit tests, instrumentation tests and device review; retain logs and APK SHA-256 only when actually produced.

## Audit actions completed
- Read current branch metadata and confirmed the branch head SHA above.
- Read Gradle files, Android manifest, MainActivity, GfmApp, theme, localization resources, domain policy, migration source, SQL overlay, test inventory and verification documents.
- Inspected directory listings for data, domain, app DI/navigation, tests, resources and assets.
- Added this audit report only; no Kotlin, SQL, Gradle or Android resource source was modified.

## Outstanding issues
- Exact repaired v2 source provenance and complete source transfer are still required.
- Current Gradle/Android toolchain is not available in this audit environment; no new build or test was run.
- The branch remains not ready for AI Studio implementation handoff.

## References
- `docs/architecture/GFM_V3_DATABASE_RECONSTRUCTION_SLICE_1.md`
- `docs/testing/GFM_V3_DATABASE_SLICE_1_VERIFICATION_2026-11-30.md`
- `docs/testing/GFM_V3_FULL_V2_SCHEMA_OVERLAY_SMOKE_2026-11-30.md`
- `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`
- `AI_STUDIO_HANDOFF_STATUS.md`
