# GFM Feature Branch Source Map — Verified 2026-12-05

## Purpose

This document identifies the actual private GitHub feature-branch source for controlled continuation in Google AI Studio. It prevents an AI coding workspace from confusing the real GFM Android project with a README-generated replacement app.

## Verified source identity

- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Repository visibility: Private
- Branch: `feature/gfm-v3-room-migration-integration`
- Latest verified source-code checkpoint: `53d02d0230697f8528822a22acf205027c847b6d` (subsequent commits may update handoff documentation; always read the live PR head SHA before import).
- Pull request: #3 — Draft, open, unmerged
- PR URL: https://github.com/dean30-sudo/gamefowl-farm-manager-/pull/3
- PR base: `fix/gfm-v2.0.2-active-session-context`
- PR changed files at the last source-map inspection: 44 (recheck live PR metadata).
- Repository tree entries at inspection: 280
- Active Android Gradle project root: **`recovered-v2.0.2/`**

The repository was inspected through an authenticated GitHub integration. This does not mean Google AI Studio has the same GitHub authorization. AI Studio previously reported that the private branch was not publicly accessible or imported into its workspace.

## Critical project-root distinction

The repository-root folders `app/`, `core/`, `data/`, `domain/`, and `feature/` are an earlier architecture scaffold. They are NOT the active Android app. Do not build from, merge, or copy these scaffold folders into the recovered app.

Run Gradle only after changing directory to `recovered-v2.0.2/`.

## Actual active Android source inventory

### Build and application configuration
- `recovered-v2.0.2/settings.gradle.kts`
- `recovered-v2.0.2/build.gradle.kts`
- `recovered-v2.0.2/gradle.properties`
- `recovered-v2.0.2/gradlew`
- `recovered-v2.0.2/gradle/wrapper/gradle-wrapper.jar`
- `recovered-v2.0.2/gradle/wrapper/gradle-wrapper.properties`
- `recovered-v2.0.2/app/build.gradle.kts`
- `recovered-v2.0.2/app/src/main/AndroidManifest.xml`

### Core Room and data layer
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmDatabase.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmEntities.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmDaos.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/FarmSessionManager.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/migration/GfmMigrations.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/repository/GfmRepositories.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/domain/policy/GfmPolicies.kt`

### Feature/UI source
- `feature/birds/BirdsScreen.kt`
- `feature/breeding/BreedingScreen.kt`
- `feature/hatch/HatchScreen.kt`
- `feature/health/HealthScreen.kt`
- `feature/home/HomeScreen.kt`
- `feature/home/HomeViewModel.kt`
- `feature/inventory/InventoryScreen.kt`
- `feature/more/MoreScreen.kt`
- `feature/reports/ReportsScreen.kt`
- `ui/navigation/AppDestination.kt`
- `ui/navigation/AppNavGraph.kt`
- `ui/components/GfmComponents.kt`
- `ui/theme/GamefowlFarmManagerTheme.kt`
- `ui/theme/Tokens.kt`
- `MainActivity.kt`

All paths above are relative to `recovered-v2.0.2/`.

### Tests and verification
- Android migration tests:
  - `app/src/androidTest/java/com/dean/gamefowlmanager/data/local/GfmDatabaseMigrationInstrumentedTest.kt`
  - `app/src/androidTest/java/com/dean/gamefowlmanager/data/local/GfmV3MigrationInstrumentedTest.kt`
- Unit tests:
  - `app/src/test/java/com/dean/gamefowlmanager/data/repository/V3StockUnitsTest.kt`
  - `app/src/test/java/com/dean/gamefowlmanager/domain/policy/GfmPoliciesTest.kt`
- SQLite/source contract checks:
  - `verification/recovered_v2_safety_guards_test.py`
  - `verification/sqlite_contract_test.py`
  - `verification/gfm_v3_migration_contract_test.py`
  - `verification/gfm_v3_full_schema_overlay_test.py`
  - `verification/gfm_v3_integer_stock_test.py`

## Verified implementation facts from current source

- Room database annotation declares schema version 5 and `exportSchema = true`.
- Registered migration chain is 1→2→3→4→5.
- Integer stock uses SQLite INTEGER / Kotlin Long base units and exact decimal conversion.
- Feeding observation is separate from explicit feed issue; explicit feed issue posts an idempotent append-only stock movement.
- Canonical active Hatch source is egg collection lot → incubation assignment → hatch outcome, with assignment-scoped chick events and Bird source links. Legacy hatch tables are preserved read-only.
- C-10 repository code checks active session initiator, distinct initiator/approver/verifier membership IDs, active verifier, owner/manager approver, evidence URI/MIME/SHA-256, eligible original movement, quantity cap, physical count reconciliation and append-only reversal metadata.
- The source itself acknowledges that distinct local membership IDs do not prove distinct humans. The product-owner security gate remains unresolved; C-10 posting must remain disabled until the approved identity/re-authentication model is enforceable.
- No destructive Room migration fallback was found in the inspected database builder excerpt.

## Known evidence gaps — do not report as complete

1. Only Room schema snapshot `2.json` exists under `app/schemas/com.dean.gamefowlmanager.data.local.GfmDatabase/`, even though the current Room annotation declares version 5 and schema export enabled. Generate and review required intermediate/target snapshots.
2. Current-head Android Gradle build and APK are not verified.
3. Full populated Room migration execution through v5, including Room instrumentation on a real emulator/device, remains outstanding.
4. Latest inspected GitHub Actions run #47495339928 for HEAD `ea36b1b...` failed in source/SQLite and Android build jobs, with no step records or downloadable logs; instrumentation was skipped. This is insufficient to identify a source-level failure or to claim a pass.
5. Backup/Restore is not complete; cryptographic/KDF and recovery-policy approval gates remain.
6. Burmese/English resource parity, accessibility and runtime UI verification remain outstanding.
7. PR #3 remains Draft and unmerged. Do not merge, publish, deploy, or change signing configuration.

## Required AI Studio import and continuation procedure

1. Import the private repository using an authenticated GitHub import flow and select the exact branch above.
2. If the branch cannot be selected/imported, do not claim the source was imported. Use an authorized file-transfer route to provide the actual `recovered-v2.0.2/` tree with paths preserved.
3. Verify that the workspace contains the files listed above and report its exact commit SHA. A pasted URL alone is not proof of repository access.
4. Read, in order:
   - `AI_STUDIO_START_HERE.md`
   - `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`
   - `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`
   - `AI_STUDIO_NO_ZIP_TRANSFER.md`
   - `recovered-v2.0.2/PROJECT_HANDOVER.md`
   - `recovered-v2.0.2/GFM_V3_ROOM_MIGRATION_INTEGRATION.md`
5. Work only inside `recovered-v2.0.2/` unless a reviewed plan explicitly says otherwise.
6. Continue implementation, tests, migration/schema exports, build and device validation. Do not stop at an audit.
7. Preserve the original source and keep changes on a reviewable branch/diff. Do not merge or publish.

## Provenance note

This branch is a reconstructed successor based on recovered GFM v2.0.2 source. It is not claimed to be a byte-for-byte recovered historical final v3 source set. Treat generated alternatives as separate and unapproved unless reviewed and explicitly accepted.

## Database migration test update — 2026-12-05

At source-code checkpoint `53d02d0230697f8528822a22acf205027c847b6d`:

- The Room v2→v5 chain has an instrumented populated-data migration test that validates farm, owner, membership and bird preservation, presence of the v5 hatch event table, and foreign-key integrity.
- Intermediate v2→v3 and v2→v4 tests apply the actual migration objects transactionally without requiring untracked v3/v4 Room schema JSON.
- The end-to-end v2→v5 test uses the v5 schema exported by KSP during the Android test build. The repository currently tracks v2 schema only; successful build output must be inspected before treating v5 schema export as verified.
- CI run #184 and follow-up run #47541742515 did not execute job steps and exposed no logs. No current branch build pass is claimed.

- Android persistence smoke test added at the same checkpoint: it inserts a farm, owner membership and bird through Room DAOs, closes/reopens the database, then checks that those records and foreign keys remain valid. This verifies core local persistence, not every UI workflow.
