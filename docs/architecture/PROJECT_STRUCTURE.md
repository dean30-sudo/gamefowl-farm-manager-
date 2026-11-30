# GFM V1 Android Project Structure

Status: proposed scaffold only; not an imported or build-verified Android source tree.

## Product scope

- Android, offline-first, local data.
- Five main destinations: Home, Birds, Breeding, Hatch, More.
- V1: Health & Vaccination, Feeding observations (no automatic stock deduction), Inventory & Stock, read-only Reports, Settings, Backup & Restore.
- Excluded: Finance, cloud sync/accounts, subscriptions/billing, farm assets/structures, maps, maintenance and per-egg CRUD.
- Visual direction: premium editorial field-journal + agricultural operations dashboard. Palette: forest green #173B32, deep green #10231F, ivory #F6F4EE, sage and restrained brass #C6A66B.

## Proposed source tree

```text
app/src/main/java/com/dean/gamefowlmanager/app/{navigation,di}
app/src/main/res/{values,values-en,values-my,drawable,mipmap}
core/{common,designsystem,ui,database,datastore,localization,validation,backup,security}
feature/{dashboard,birds,breeding,hatch,health,feeding,inventory,reports,settings}
domain/{model,repository,usecase}
data/{local/{entity,dao,migration,converter},repository,mapper,backup,attachment}
docs/{architecture,decisions,testing,release}
gradle/wrapper
```

## Architecture boundaries

- `app`: application composition, Activity, navigation and DI wiring.
- `core/designsystem`: Material 3 theme, tokens, typography, shapes and primitives.
- `core/ui`: shared state-independent widgets and common screen states.
- `core/database`: Room database, entities, DAOs, converters and migrations.
- `core/datastore`: preferences only, never duplicate business records.
- `domain`: pure Kotlin business models, repository contracts and use cases; no Android, Compose, Room or Hilt dependencies.
- `data`: repository implementations, local data sources and persistence mapping.
- `feature/*`: Compose screens, ViewModels, immutable UI state, events and feature components.
- `core/backup`: versioned backup/restore orchestration and integrity checks.

Dependency direction: Presentation -> domain contracts/use cases <- data implementations. App composes and injects implementations. Features never access DAOs directly. Business writes go through use cases/repositories and transactions. Keep a single Android app module initially; introduce Gradle feature modules only when justified.

## Feature pattern

`presentation/` (screens, ViewModel, immutable UiState, events, components); optional `domain/` (meaningful feature-specific use cases); optional `data/` (feature-owned mappings/implementation). Avoid duplicate abstractions.

## Persistence and integrity

- Room/SQLite is the source of truth for operational records.
- Explicit tested migrations; no destructive production migrations.
- Transactions for multi-record operations; stable IDs and documented timestamp/timezone policy.
- Preserve correction/audit events for C-07; never silently overwrite history.
- Stock movement ledger must reconcile; balances are derived.
- Hatch outcomes cannot exceed assignments; chick creation requires explicit selection.
- Do not claim offline separation-of-duty enforcement for a single actor; disable restricted reversal if policy cannot be enforced.
- Backups include DB and referenced attachments with version/manifest/checksum validation. Validate and stage restore before replacing live data.

## UI conventions

Jetpack Compose + Material 3; MVVM + StateFlow + unidirectional data flow. ViewModels call use cases; composables render state and emit events. Explicit Loading, Empty, Content and Error states. Burmese and English string resources; no hard-coded user-facing text. Accessible semantics, scalable typography, adequate contrast and minimum 48dp touch targets. Offline is normal, not an error state.

## Naming and tests

Screens `BirdListScreen.kt`; ViewModels `BirdListViewModel.kt`; state `BirdListUiState.kt`; use cases `CreateBirdUseCase.kt`; Room types `BirdEntity.kt`, `BirdDao.kt`, `GfmDatabase.kt`, `Migration_X_Y.kt`. Tests mirror production paths and end in `Test.kt`.

Test use cases, validators, mappers, ViewModels; Room DAOs/constraints/transactions/migrations; repositories; Compose navigation/forms/accessibility/states; backup/restore corruption and compatibility; C-07/C-10, inventory and hatch invariants; Burmese/English and offline device behavior.

## Build policy

Do not invent Gradle wrapper, AGP, Kotlin, JDK, compileSdk or dependency versions in this scaffold. Import the latest verified source/build configuration, reconcile compatibility and lock versions after testing. Never commit signing keys, secrets or credentials.

## Scaffold status

This document specifies intended folders and boundaries. `.gitkeep` files preserve empty directories. No Android implementation, Gradle wrapper, dependency resolution, build or device test is claimed.
