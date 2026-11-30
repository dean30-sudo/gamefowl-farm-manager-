# GFM v2.0.2 Architecture Implementation Plan — 2026-11-30

## Current verified architecture

Compose Screens
→ ViewModels (several are colocated in feature screen files)
→ 6 Repositories
→ 6 DAOs
→ Room Database v2 (43 entities)

Cross-cutting:
- Hilt DI
- Navigation Compose
- Coroutines / Flow
- Domain policy functions
- SharedPreferences-backed farm/operator/theme session

The architecture is already a meaningful offline-first Android foundation. It is not a blank scaffold. The next step is controlled hardening and separation of responsibilities, not a greenfield rewrite.

## Confirmed gaps against the approved target

| Area | Recovered source | Target |
|---|---|---|
| UI state | Compose + ViewModels | Keep MVVM/UDF; move ViewModels into dedicated files |
| Domain operations | Repositories called directly by ViewModels | Explicit Use Cases for business operations |
| Persistence | Room v2, 43 entities, 6 DAOs | Preserve canonical schema and migrations |
| DI | Hilt | Keep Hilt, add use-case bindings only where needed |
| Preferences | SharedPreferences in FarmSessionManager | Migrate to Preferences DataStore |
| Localization | One app-name string resource; UI strings largely hard-coded | Burmese + English resource parity |
| Backup | Warning placeholder only | Versioned encrypted backup with attachments, checksums, staging, validation and rollback |
| C-10 reversal | ID-based three-person checks | Disabled until distinct human identity and durable physical verification are proven |
| Feeding | Repository is observation-only; old UI copy implied deduction | UI copy corrected to observation-only |
| Tests | SQLite contract tests; no JVM unit tests; Android instrumentation source did not run | JVM, Room migration, repository, ViewModel, Compose and device tests |

## Target package boundaries

app/
  app/di/
  data/local/entities/
  data/local/dao/
  data/local/migration/
  data/repository/
  domain/model/
  domain/policy/
  domain/usecase/farm/
  domain/usecase/bird/
  domain/usecase/breeding/
  domain/usecase/hatch/
  domain/usecase/health/
  domain/usecase/inventory/
  domain/usecase/reports/
  feature/home/
  feature/birds/
  feature/breeding/
  feature/hatch/
  feature/health/
  feature/inventory/
  feature/reports/
  feature/more/
  ui/components/
  ui/navigation/
  ui/theme/
  backup/

Do not split all files mechanically. Introduce boundaries incrementally and preserve existing package contracts until tests prove the move safe.

## Proposed Use Cases

Start with operations that enforce important invariants or span multiple tables:

1. CreateFarmWithOwnerUseCase
2. CorrectBirdStatusUseCase
3. CreatePairingUseCase
4. AssignEggLotToIncubationUseCase
5. RecordAggregateHatchOutcomeUseCase
6. RecordHealthObservationUseCase
7. RecordVaccinationUseCase
8. ReceiveInventoryStockUseCase
9. RecordStockConsumptionUseCase
10. RecordFeedingObservationUseCase
11. CreateBackupUseCase
12. RestoreBackupUseCase

Use Cases should delegate persistence to repositories, validate domain invariants, and own transaction boundaries when a workflow spans multiple repository operations. Avoid adding trivial wrapper classes for every DAO method.

## Non-negotiable data invariants

- Hatch assignment total for a source lot must never exceed source-lot capacity, including concurrent writes.
- Cumulative outcomes for an assignment must never exceed assigned quantity.
- Managed chick creation is an explicit separate operation; aggregate outcomes do not silently create managed bird records.
- Feeding observations never auto-deduct inventory.
- Inventory balances are derived from append-only stock movements; never store an independently editable balance.
- Bird status corrections preserve original event history and append an approved successor event.
- C-10 reversal stays blocked until independent human separation and durable physical verification can be enforced. Distinct IDs are not proof.
- Reports are read-only.
- Restore stages and validates the entire database plus attachments before replacing live data; preserve rollback capability.

## Sequenced execution

### Phase A — Make the recovered source buildable
- [x] Recover the 47 staged UTF-8 source/project files through Dropbox content extraction and compare critical source files with the recovered GitHub snapshot.
- [x] Restore the official Gradle 8.13.0 wrapper JAR from upstream Gradle tag v8.13.0; verify its Git blob SHA against upstream.
- [x] Set the Linux `gradlew` script to executable mode 100755.
- [x] Reconstruct a valid Android manifest from verified application/activity/resources; XML parsing passes, but byte-for-byte equivalence to the original is not proven.
- [x] Establish the recovered and hardened v2.0.2 source as the active Gradle project root on isolated branch `integration/gfm-v2.0.2-active-root`.
- [ ] Obtain a build-capable environment with Gradle 8.13 and Android SDK API 36, then run a clean build on this exact branch.
- [ ] Verify the manifest against the original APK/source and independently recompute the raw source archive SHA-256.

### Phase B — Safety fixes and baseline tests
- Keep the feeding UI correction and C-10 fail-closed changes.
- Run the complete SQLite contract suite.
- Add Kotlin unit tests for domain policy.
- Run actual Room fresh-create and 1→2 migration tests with the exported v1 fixture and v2 schema.
- Test migration refusal paths without data loss.

### Phase C — Architecture hardening
- Extract ViewModels into their own files.
- Add Use Cases around multi-table workflows and critical invariants.
- Introduce Preferences DataStore and migrate existing SharedPreferences safely.
- Add repository and transaction/concurrency tests.

### Phase D — Product completeness
- Implement backup/restore and attachments.
- Extract all user-facing text to resources and complete Burmese/English parity.
- Review accessibility, empty/loading/error states, and premium visual consistency.
- Keep Finance and other explicitly excluded features out of V1.

### Phase E — Release candidate
- Clean build from a fresh environment.
- Unit, Room migration, instrumentation, UI and device tests.
- Manual farm workflow acceptance.
- APK metadata and SHA-256 verification.
- Release signing remains user-controlled; do not create or expose signing secrets.

## Current readiness
**Integrated as an isolated active-root candidate, but not yet build-verified.** The official Gradle 8.13.0 wrapper JAR is restored and the recovered v2.0.2 source is now at the Gradle project root on `integration/gfm-v2.0.2-active-root`. The Android manifest is a clearly labelled valid reconstruction, not a byte-for-byte recovery. No clean build, Room/KSP compile, instrumentation run, APK build or device verification has been performed on this exact branch.
