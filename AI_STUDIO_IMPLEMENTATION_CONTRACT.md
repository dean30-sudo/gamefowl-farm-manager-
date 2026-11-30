# AI Studio Implementation Contract — GFM

Status: mandatory execution instructions for a coding agent. This contract does not claim the app is complete.

## Role
Act as an implementation engineer working from an existing, version-controlled Android project. ChatGPT's approved repository specifications and reviewed commits define the intended result. You are not the product owner and must not redesign requirements unilaterally.

## Non-negotiable constraints
1. Android native application: Kotlin + Jetpack Compose + Material 3.
2. Offline-first: Room/SQLite is the source of truth for business records. No cloud account or network is required for core workflows.
3. Burmese and English localization for every user-facing string.
4. No Finance feature in V1.
5. Preserve audit/event history and existing user data. No destructive schema shortcuts.
6. No fake/demo data in production workflows; no mock screen presented as a completed feature.
7. No TODO, FIXME, placeholder implementation, empty click handler, or hard-coded fake success in a phase declared complete.
8. Do not change applicationId, package identity, signing configuration, versioning policy, or release credentials without explicit authorization.
9. Do not merge to default branch, publish, deploy, or modify external integrations.
10. Do not introduce paid services or unnecessary dependencies. Explain any unavoidable new dependency.

## Required execution loop
For each phase:
1. Read the relevant specification and acceptance criteria.
2. Inspect existing code and dependency graph.
3. Write a short impact plan listing files to add/change and data migration implications.
4. Implement the smallest coherent vertical slice.
5. Add or update unit, database, migration, and UI tests appropriate to the slice.
6. Run tests and build tasks available in the imported environment.
7. Inspect test reports and build outputs; do not rely on command exit alone.
8. Fix regressions before proceeding.
9. Update the implementation status matrix with exact evidence.
10. Commit the phase to a dedicated working branch; do not merge without approval.

## Architecture boundaries
- Compose UI -> ViewModel/state holder -> use case/repository -> DAO -> Room.
- UI must not access DAOs directly.
- Multi-table business writes must be transactional.
- Expose observable reads with Flow/StateFlow where appropriate.
- Keep persisted enum keys stable and localize labels at presentation.
- DataStore is for preferences, not business records.
- Use stable IDs and a documented timestamp policy.

## Business invariants
- Hatch assignment is positive and cannot exceed available source-lot capacity; concurrent writes cannot over-allocate.
- Aggregate outcome totals cannot exceed assigned quantity; invalid writes fail atomically.
- Managed chick creation is explicit, never an implicit side effect of aggregate outcome entry.
- Feeding observations never deduct inventory automatically.
- Inventory balances are derived from append-only movements, not independently editable.
- Bird status corrections preserve original status events and require authorization, reason, and audit history.
- Stock reversal must fail closed unless real separation of duties and durable physical verification can be enforced. Distinct ID strings alone do not prove distinct humans. When offline controls cannot prove this, disable the restricted reversal workflow.
- Reports are read-only projections.
- Backup restore must stage and validate the archive and database before touching live data; a failed restore must leave live data unchanged.

## UI quality requirements
- Premium, coherent design system; consistent spacing, typography, color, shape, elevation, iconography and interaction states.
- Every screen must implement loading, empty, content and error states where relevant.
- Forms require validation, clear field labels, keyboard behavior and actionable errors.
- Destructive actions require confirmation and explain consequences.
- Burmese layouts must be checked for font rendering, line wrapping and accessibility.
- Do not claim premium quality without screenshots and device/emulator review.

## Phase completion gate
A phase may be marked COMPLETE only if:
- all acceptance criteria for that phase are mapped to concrete code;
- no unresolved placeholder remains in scope;
- relevant tests pass and reports are retained;
- build succeeds for the target variant;
- migrations are tested against the prior schema;
- changed files and commit SHA are recorded;
- limitations are explicitly listed.

If environment limitations prevent a test, mark it NOT RUN with the exact reason. Never mark it PASS.

## Final handoff requirements
Provide:
- source branch and exact commit SHA;
- feature-by-feature implementation matrix;
- database schema and migration inventory;
- build command and build result;
- unit/instrumentation test results;
- APK path, package name, version and SHA-256 if an APK was actually built;
- screenshots/device test evidence;
- unresolved issues and deviations.

Do not claim APK creation, installation, testing, or release readiness without inspectable evidence.
