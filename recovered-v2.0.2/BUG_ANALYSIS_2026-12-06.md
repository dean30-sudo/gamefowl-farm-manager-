# GFM v2.0 Bug Analysis — 2026-12-06

## Objective

Deep source-level bug analysis of the current `feature/gfm-v3-room-migration-integration` branch across Kotlin/Compose, Room/migrations, Gradle/dependencies, navigation/UI, and security/data integrity.

## Evidence baseline

- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Branch: `feature/gfm-v3-room-migration-integration`
- Starting source HEAD: `3c303e97992fb8900a28ba337955910e23b69b54`
- Review method: current GitHub branch files and source-level control-flow/SQL inspection.
- No Android build, unit-test, emulator, or instrumentation command was executed in this analysis session.

## Confirmed finding

### BUG-INV-001 — lot-specific issues could overdraw aggregate item stock

**Severity:** High  
**Area:** Integer stock ledger / data integrity  
**Status:** Fix committed; instrumentation regression test authored, not yet executed.

**Affected source before fix**
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/repository/GfmRepositories.kt` — `V3StockRepository.recordMovement`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmDatabase.kt` — `trg_v3_stock_no_negative_balance`

**Reproduction**
1. Receive 1,000 base units into a lot.
2. Receive another 1,000 base units for the same item with `lot_id = NULL`.
3. Issue 1,500 units without a lot.
4. Attempt to issue 1,000 units from the first lot.

Before the fix, the third operation left aggregate item stock at 500 while the lot still showed 1,000. The fourth operation checked only the lot balance and could be accepted, resulting in aggregate item stock of -500.

**Root cause**
- Kotlin checked the item-wide balance only for movements whose `lotId` was null.
- For lot-specific movements, Kotlin checked only the selected lot balance.
- The SQLite trigger used the same mutually exclusive check, so direct SQL writes were not protected against the mixed allocated/unallocated case either.

**Fix committed**
- Every outbound movement now checks aggregate item balance.
- Lot-specific outbound movements additionally check selected-lot balance, lot quality, and expiry.
- The SQLite trigger checks aggregate item balance first, then selected-lot balance.
- The existing trigger is explicitly dropped before recreation so databases that already contain the old `IF NOT EXISTS` trigger receive the corrected definition when the schema contract is installed on open.

**Regression test added**
- `app/src/androidTest/java/com/dean/gamefowlmanager/data/local/V3StockAggregateBalanceInstrumentedTest.kt`
- Covers the mixed allocated/unallocated stock scenario, asserts the aggregate overdraw is rejected, and confirms a valid issue remains accepted.

## Other reviewed areas

- Room entity/DAO and migration source reviewed, including migration chain 2→3→4→5 and schema contract installation.
- Navigation route wiring and app manifest/build configuration reviewed.
- Current Android workflow reviewed; it contains source/SQLite verification, Android build, and API 35 instrumentation jobs.
- No additional reproducible Kotlin/Compose, migration, Gradle, or navigation defect is asserted in this report. This is not a claim that those areas are fully runtime-verified.

## Explicit exclusions

- Completed C7 remains closed and was not reopened.
- Completed C10 multi-owner support remains closed and was not reopened.
- The separate stock-reversal security gate remains fail-closed and was not enabled or redesigned.
- Original archives and the default branch were not modified.
- The existing draft pull request was not merged.

## Verification status

| Check | Status |
|---|---|
| Source review | Completed for the inspected files |
| Kotlin aggregate balance guard | Updated in branch |
| SQLite aggregate balance trigger | Updated in branch |
| Regression instrumentation test | Added; execution pending |
| Gradle compile/build | Not run |
| Android emulator instrumentation | Not run |
| Release/runtime verification | Not run |

## Next step

Run the repository's Android build and API 35 instrumentation workflow. Treat the new regression test and all other tests as unverified until actual run results are available.
