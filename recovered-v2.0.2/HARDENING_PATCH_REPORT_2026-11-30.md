# GFM v2.0.2 Hardening Patch Report — 2026-11-30

## Objective
Apply low-risk corrections to two verified product-policy conflicts in the recovered v2.0.2 source, on an isolated implementation branch.

## Branch baseline
- Branch: `implementation/gfm-v2.0.2-hardening`
- Parent recovery snapshot commit: `25860d05e11af5cfd56b9b576ace51fdd8154814`
- Recovered source remains under `recovered-v2.0.2/`; it is not yet installed as the repository's active Gradle root.
- The incomplete `integration/gfm-v3-database` branch was not modified.

## Changes applied

### 1. Feeding is explicitly an observation
Updated `feature/inventory/InventoryScreen.kt`:
- Changed the section heading to “Log Feeding Observation”.
- Changed the source lot label to “Observed Feed Lot”.
- Changed the action button to “Record Feeding Observation”.
- Changed success feedback to explicitly say inventory balance was not changed.

The existing repository method `InventoryRepository.recordFeeding` already only inserts a `FeedingRecordEntity`; it does not insert a stock movement. This patch aligns UI language with actual behavior and the approved invariant that feeding observations never auto-deduct stock.

### 2. C-10 stock reversal fails closed
The offline application cannot prove that three different person IDs represent three different humans or independently verify a physical check. C-10 reversal is therefore disabled until durable, independently verifiable separation-of-duties evidence exists.

Applied at multiple layers:
- UI: removed the interactive reversal workflow and replaced it with a clear disabled-state explanation. Existing historical reversal rows remain visible.
- Repository: `reverseVaccinationUsage` now throws `C10PhysicalVerificationUnavailable` before writing anything.
- Domain policy: `validateStockReversal` always fails closed with the same policy violation.
- Room guard contract: the previous ID/role-only reversal trigger is dropped and replaced with triggers blocking all new `REVERSAL_INBOUND` movements and `stock_reversal_requests`. The trigger installation callback runs on both database creation and open, replacing the older trigger on existing v2 databases.
- Canonical SQLite SQL asset: updated with the same two fail-closed triggers.
- SQLite contract test: replaced positive reversal acceptance tests with a test asserting both inbound movement and reversal-request inserts are rejected.

Historical reversal rows are not deleted or rewritten. The new guards prevent new reversal writes.

## Additional source provenance verification — 2026-12-01
The connected Dropbox `fetch` tool successfully extracted the source ZIP text directly. A separate comparison against the recovery branch confirmed exact text matches (after trimming extraction-only trailing newlines) for 12 files:
- Core: `GfmDatabase.kt`, `GfmEntities.kt`, `GfmDaos.kt`, `GfmRepositories.kt`.
- Feature UI: `BirdsScreen.kt`, `BreedingScreen.kt`, `HatchScreen.kt`, `HealthScreen.kt`, `HomeScreen.kt`, `InventoryScreen.kt`, `MoreScreen.kt`.
- Build/project docs: `PROJECT_HANDOVER.md`, `README.md`, and app `build.gradle.kts`.

Seven additional critical files were separately compared in the source-recovery follow-up: v2 SQL asset, Room schema snapshot, `REPAIR_VERIFICATION.md`, and others. All seven matched exactly. This confirms the staged text source matches Dropbox extraction for 12 individually checked source files plus seven additional critical files. It does not verify raw ZIP SHA-256 or binary artifacts.

## Verification performed
- Read back all six changed source/test files from the implementation branch.
- Retrieved the official Gradle 8.13.0 wrapper JAR from the upstream Gradle repository, added it as a binary Git blob, and re-fetched it in base64 to confirm its Git blob SHA and base64 content match upstream exactly.
- Set the Linux `gradlew` script's Git mode to executable (`100755`).
- Updated the recovery-artifact status document to distinguish the restored wrapper JAR from the still-reconstructed manifest.
- Static checks confirm the old ID-only C-10 trigger body is absent and the new inbound/request guards are present.
- A separate minimal SQLite smoke test executed the two new trigger definitions: both prohibited insert operations raised `sqlite3.IntegrityError`, and both affected tables remained at zero new rows.
- The updated full SQLite contract test suite was **not run** in this environment.
- No Gradle build, Room/KSP compile, Android instrumentation test, APK build, or device test was run on this branch.

## Outstanding build blockers
- The original ZIP's `AndroidManifest.xml` was stripped by text extraction. The lossy copy was replaced by a clearly labelled reconstructed manifest. It is valid XML and references the verified Application class, Activity, app-name string and theme, but it is not byte-for-byte verified against the original and must be reviewed before release.
- The official Gradle 8.13.0 wrapper JAR has now been restored from the upstream `gradle/gradle` repository tag `v8.13.0`. Its Git blob SHA `9bbc975c742b298b441bfb90dbc124400a3751b9` matches the upstream blob exactly. `gradlew` has Git executable mode `100755`.
- The recovered source is still isolated under a subdirectory; it has not been integrated as the repository root.
- The local audit runtime has Java 21 but no Gradle executable or Android SDK/ADB. The wrapper still needs to download the Gradle distribution, and this runtime cannot resolve external DNS; therefore no Android build/device test was run.
- No clean build or runtime verification has been produced for this branch.

## Remaining architecture/product work
1. Restore the original manifest and wrapper JAR and validate the full source snapshot.
2. Establish the recovered v2 source as the canonical app baseline on a clean integration branch; reconcile the v3 database overlay only after schema identity checks.
3. Introduce explicit feature Use Case boundaries; current ViewModels call repositories directly.
4. Implement a real staged, checksummed, rollback-safe backup/restore workflow including attachments.
5. Complete Burmese/English localization; many user-facing strings remain hard-coded English.
6. Add and run JVM tests, Room migration tests, transaction/concurrency tests, UI tests, and device verification.
7. Review C-07 and all remaining C-10 inventory constraints against the approved acceptance contract.

## Action integrity
- Changes were made only on `implementation/gfm-v2.0.2-hardening`.
- No default-branch merge, release signing, deployment, or publishing was performed.
- No Dropbox files were modified.
