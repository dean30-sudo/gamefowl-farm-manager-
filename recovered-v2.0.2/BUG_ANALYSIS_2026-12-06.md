# GFM v2.0 Bug Analysis — 2026-12-06

## Objective

Deep source-level bug analysis of the current `feature/gfm-v3-room-migration-integration` branch across Kotlin/Compose, Room/migrations, Gradle/dependencies, navigation/UI, and security/data integrity.

## Evidence baseline

- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Branch: `feature/gfm-v3-room-migration-integration`
- Starting source HEAD: `3c303e97992fb8900a28ba337955910e23b69b54`
- Latest reviewed source HEAD for this report: `09a24f55a7dcd9837fe8ebeae90541f0617f311b`
- Review method: current GitHub branch files, SQL guard definitions, repository control flow, and GitHub Actions logs.
- No local Android build was run. GitHub Actions Android build and emulator instrumentation are in progress/pending; no PASS is claimed for them.

## Confirmed findings and fixes

### BUG-INV-001 — lot-specific issues could overdraw aggregate item stock

**Severity:** High  
**Area:** Integer stock ledger / data integrity  
**Status:** Production source fixed; regression tests added; source/SQLite contract CI now passes.

**Affected source**
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/repository/GfmRepositories.kt` — `V3StockRepository.recordMovement`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmDatabase.kt` — `trg_v3_stock_no_negative_balance`

**Reproduction**
1. Receive 1,000 base units into a lot.
2. Receive another 1,000 base units for the same item with `lot_id = NULL`.
3. Issue 1,500 units without a lot.
4. Attempt to issue 1,000 units from the first lot.

Before the fix, the third operation left aggregate item stock at 500 while the lot still showed 1,000. The fourth operation checked only the lot balance and could be accepted, resulting in aggregate item stock of -500.

**Root cause**
- Kotlin checked item-wide balance only for movements whose `lotId` was null.
- For lot-specific movements, Kotlin checked only the selected lot balance.
- The SQLite trigger used the same mutually exclusive check, so direct SQL writes were not protected against the mixed allocated/unallocated case either.

**Fix committed**
- Every outbound movement now checks aggregate item balance.
- Lot-specific outbound movements additionally check selected-lot balance, lot quality, and expiry.
- The SQLite trigger checks aggregate item balance first, then selected-lot balance.
- The existing trigger is explicitly dropped before recreation so databases that already contain the old `IF NOT EXISTS` trigger receive the corrected definition when the schema contract is installed on open.

**Regression tests**
- `app/src/androidTest/java/com/dean/gamefowlmanager/data/local/V3StockAggregateBalanceInstrumentedTest.kt`
- `verification/gfm_v3_integer_stock_test.py`
- Both cover the mixed allocated/unallocated stock scenario. Execution of the Android instrumentation test is pending; the Python integer-stock contract suite has passed on the latest CI run.

### BUG-SESSION-001 — invalid operator session silently fell back to another staff member

**Severity:** High  
**Area:** Session integrity / authorization context  
**Status:** Fixed in source; source safety guard passes.

**Affected source**
- `app/src/main/kotlin/com/dean/gamefowlmanager/MainActivity.kt`

**Root cause**
- Startup session synchronization selected the first active owner or first active staff member when the stored operator was missing or inactive.
- The UI's resolved operator flow repeated the same fallback.
- This could silently change the identity used as the active operator instead of requiring explicit selection.

**Fix committed**
- The active operator is now resolved only by the exact selected `personId` when that membership is active.
- If the stored operator is no longer valid, the session actor is cleared while preserving the farm session.
- Write operations remain fail-closed until an operator is explicitly selected in Settings.
- The completed C10 multi-owner capability was not changed or re-audited.

### TEST-GUARD-001 — navigation guard expected a hard-coded English label

**Severity:** Low  
**Area:** Test reliability / localization  
**Status:** Fixed in verification script; source safety guard passes.

The Home screen correctly uses `stringResource(R.string.module_feeding)` for the localized Feeding quick action, but the source guard expected a literal `QuickActionButton("Feeding"`. The guard now asserts the localized resource usage rather than requiring hard-coded English UI text. No production navigation behavior was changed for this issue.

### TEST-FIXTURE-001 — repeated stock-reversal validation reused a unique attachment ID

**Severity:** Low  
**Area:** Python SQLite contract test fixture  
**Status:** Fixed in verification script; integer-stock contract suite passes.

The expired-lot reversal test first inserted evidence metadata before the intentionally invalid case was rejected. Its second attempt reused the same primary-key attachment ID, so the fixture failed with a uniqueness error before reaching the intended validation. Each fixture attempt now uses a unique attachment ID.

The copied Python SQLite DDL was also updated to mirror the corrected aggregate item-balance trigger, and a mixed lot/unallocated regression case was added. This is test-fixture coverage for the separate stock-reversal security gate; it is not the completed C10 multi-owner feature.

## Other reviewed areas

- Room entity/DAO and migration source reviewed, including migration chain 2→3→4→5 and schema contract installation.
- Navigation route wiring, Settings operator selection, app manifest, Gradle configuration, and the GitHub Actions workflow reviewed.
- The first CI run exposed the operator fallback and stale navigation guard. Both were corrected.
- The next CI run exposed the repeated attachment-ID fixture collision. It was corrected, and the latest source/SQLite guard job reports success.
- No additional reproducible Kotlin/Compose, migration, Gradle, or navigation defect is asserted here. This is not a claim that those areas are fully runtime-verified.

## Explicit exclusions

- Completed C7 remains closed and was not reopened.
- Completed C10 multi-owner support remains closed and was not reopened.
- The separate stock-reversal security gate remains fail-closed and was not enabled or redesigned.
- Original archives and the default branch were not modified.
- The existing draft pull request was not merged.

## Verification status at report update

| Check | Status |
|---|---|
| Source review | Completed for inspected files |
| Item-wide Kotlin balance guard | Updated |
| SQLite aggregate balance trigger | Updated |
| Operator fallback removal | Updated |
| Python regression / fixture corrections | Updated |
| Source safety guards | PASS on latest CI run |
| SQLite contract suite | PASS on latest CI run |
| v3 migration contract suite | PASS on latest CI run |
| Full-schema overlay suite | PASS on latest CI run |
| v3 integer stock contract suite | PASS on latest CI run |
| Android Gradle build | In progress on GitHub Actions |
| Android instrumentation / emulator | Pending Android build completion |
| Release/runtime verification | Not run |

## Next step

Wait for the Android build and API 35 instrumentation workflow. Treat those results as unverified until GitHub Actions reports actual completion.
