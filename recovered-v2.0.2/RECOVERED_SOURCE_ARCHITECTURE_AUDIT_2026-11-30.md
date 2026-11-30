# GFM v2.0.2 Recovered Source Architecture Audit — 2026-11-30

## Objective
Recover and inspect the owner-provided GFM v2.0.2 repaired source already stored in Dropbox, compare it with the incomplete v3 scaffold, and identify safe next implementation steps.

## Recovery provenance
- Dropbox source folder: `/Gamefowl Farm/GFM2.0.2/`
- Source archive inspected: `GFM_v2.0 (1).zip`, 192,244 bytes; Dropbox content hash `600a55dc64c3cee54ee9389d7c66a175ed1f1a64a8f0e4d1988ec638fda32da5`.
- Adjacent `SHA256SUMS.txt` records `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d` for `GFM_v2.0.2_Repaired_source.zip`. The sidecar filename differs from the Dropbox display filename; this audit did not independently recompute SHA-256 over the raw ZIP bytes.
- Dropbox ZIP text extraction exposed 48 source-package paths. 47 UTF-8 text files were staged under `recovered-v2.0.2/` on this branch.
- Binary `gradle/wrapper/gradle-wrapper.jar` was not imported because the text extraction interface cannot transfer binary bytes.
- Dropbox text extraction stripped XML markup from the original `AndroidManifest.xml`. The staged manifest is therefore invalid and MUST NOT be used for a build. The `strings.xml` and `themes.xml` files were restored from their individually uploaded standalone Dropbox text files. The manifest remains an outstanding binary-safe recovery item.
- This is a review copy, not an active Gradle project root. No original application files were overwritten.

## Architecture facts verified from recovered source

### Build and app shell
- Android Gradle Plugin 8.13.0; Kotlin/Compose plugins 2.2.20; Room 2.7.1; Hilt 2.57.2; KSP 2.2.20-2.0.4.
- compileSdk/targetSdk 36; minSdk 26; Java target 17.
- App uses Jetpack Compose, Navigation Compose, Hilt, Room and Coroutines/Flow.
- `GamefowlFarmManagerApplication` is annotated with `@HiltAndroidApp`; `MainActivity` is annotated with `@AndroidEntryPoint`.
- `AppNavGraph.kt` defines top-level Home, Birds, Breeding, Hatch and More navigation, with Health, Inventory and Reports subroutes.

### Persistence and data architecture
- `GfmDatabase` is a Room database at version 2 with `exportSchema = true`.
- Exported schema snapshot `app/schemas/.../2.json` is valid JSON; schema identity hash `6c43bb6be685706826af1275b41e0fea`; 43 Room entities are present.
- Six DAO interfaces and six repository classes are present.
- A registered Room migration 1→2 exists; the database builder calls `.addMigrations(MIGRATION_1_2)`.
- Room entities, DAO operations and repository writes include transactional operations via `db.withTransaction`.
- There is no explicit `domain/usecase` layer in this recovered source. ViewModels call repositories directly; domain policy functions are in `GfmPolicies.kt`.
- The v2 SQL contract asset and historical v1 fixture are present.

### Feature/UI integration
- Feature screens exist for Home, Birds, Breeding, Hatch, Health, Inventory, More and Reports.
- Home, Hatch and Inventory ViewModels are present; the feature code is connected to repository flows.
- Reports are presented as read-only.
- Finance and farm assets/structures/maps/maintenance/cloud accounts/subscriptions/billing are excluded from V1 per the source handover.

## Verified defects and product-policy conflicts

### HIGH — C-10 reversal relies on distinct IDs, not verifiable distinct humans
- `GfmPolicies.validateStockReversal` accepts three different person ID strings.
- `InventoryRepository.reverseVaccinationUsage` trusts Actor, Approver and Verifier IDs, then writes a `REVERSAL_INBOUND` stock movement and a reversal request.
- `GfmDatabase` trigger checks the three IDs and roles, but no durable independent physical-verification proof or human-identity control exists.
- Distinct IDs are not sufficient evidence that three distinct humans performed the actions. Per approved product policy, C-10 reversal must fail closed until a verifiable separation-of-duties mechanism exists.

### HIGH — Feeding UI contradicts observation-only business rule
- `InventoryRepository.recordFeeding` inserts a `FeedingRecordEntity` and explicitly states that feeding is observation-only; it does not create a stock movement.
- `InventoryScreen.kt` nevertheless labels the action “Log Feeding & Atomically Deduct Stock”, the button “Record Feeding & Deduct Lot”, and success feedback as a negative lot deduction.
- This is misleading and must be corrected to state that the feeding observation is recorded and inventory balance remains unchanged.

### HIGH — Backup/Restore is not implemented
- `MoreScreen.kt` displays a warning that backup and restore require a verified encrypted package; no backup/restore workflow is present in the inspected feature source.
- A staged, checksummed, rollback-safe backup including attachments remains required.

### HIGH — Localization incomplete
- Recovered resource files include only the app name in the inspected `values/strings.xml`.
- Major feature labels and messages are hard-coded English in Compose screens.
- Burmese/English parity has not been achieved.

### MEDIUM — Missing explicit Use Case layer
- ViewModels call repositories directly. Domain policy validators exist but are not organized as feature use cases.
- Add use-case boundaries for transactional business operations and keep UI state orchestration in ViewModels.

### MEDIUM — Manifest and wrapper binary unavailable in text recovery
- The staged `AndroidManifest.xml` is lossy due XML extraction.
- `gradle-wrapper.jar` was not imported.
- The recovery branch cannot be treated as buildable until these artifacts are restored through a byte-preserving route and the manifest is verified.

## Historical verification evidence (not rerun in this environment)
The recovered `REPAIR_VERIFICATION.md` reports:
- Gradle configuration, Room/KSP Kotlin compile and `assembleDebug`: PASS.
- Python SQLite contract suite: PASS 7/7; these are SQLite contract tests, not Room runtime migration tests.
- JVM unit-test task: `NO-SOURCE`, zero JVM assertions executed.
- Android instrumentation test source compile: PASS, but connected instrumentation started zero tests because the emulator did not finish booting and APK installation failed.
- Fresh Room creation, Room migration/rollback on device, app launch, visual UI/accessibility and backup/restore runtime remain unverified.
These are historical reports for the repaired v2 work copy; no new build or device test was run on this recovery branch.

## Recommended next steps
1. Keep the recovered source in its isolated recovery folder/branch; do not merge it into the incomplete scaffold yet.
2. Restore the original manifest and wrapper JAR via a byte-preserving source transfer; validate all recovered text against the original source archive.
3. Create a separate implementation branch from this recovered baseline.
4. Fix the feeding UI wording and make C-10 reversal fail closed at UI, repository and SQLite trigger layers.
5. Add use-case boundaries and comprehensive tests for invariants, transaction rollback, concurrency and migration.
6. Implement real backup/restore, then complete Burmese/English resource extraction and audit.
7. Run a clean build, JVM tests, Room migration instrumentation tests, device runtime and UI review; preserve logs and APK hashes.

## Actions completed
- Retrieved and inspected the existing Dropbox source ZIP using its text extraction capability.
- Staged 47 text files in `recovered-v2.0.2/` on a dedicated GitHub recovery branch.
- Restored `strings.xml` and `themes.xml` from standalone Dropbox files.
- Inspected database registration, Room schema snapshot, DAO/repository counts, navigation, ViewModels, feeding behavior, C-10 reversal path and backup placeholder.
- No original Dropbox files were changed. No APK was built. No device test was run. The incomplete scaffold branch was not modified.
