# Gamefowl Farm Manager — AI Studio Start Here

**Purpose:** This repository is the implementation source and specification for the GFM Android application. This file is the entry point for any coding agent importing the repository.

## Read order (mandatory)
1. `docs/architecture/CHATGPT_ONLY_EXECUTION_STATUS_2026-11-30.md`
2. `docs/architecture/GFM_V1_FEATURE_ACCEPTANCE_SPEC.md`
3. `docs/ui/GFM_V1_PREMIUM_UI_SPEC.md`
4. `docs/architecture/OFFLINE_LOCALIZATION_BACKUP_SPEC.md`
5. `docs/architecture/GFM_V3_RECONSTRUCTION_PLAN_AND_INTEGRATION_RISKS.md`
6. `docs/architecture/GFM_V3_SOURCE_RECOVERY_MATRIX.md`
7. `docs/architecture/GFM_V3_SOURCE_RECOVERY_GATE.md`
8. `docs/architecture/GFM_V3_DATABASE_RECONSTRUCTION_SLICE_1.md`
9. `docs/testing/GFM_V3_MIGRATION_ACCEPTANCE_TEST_MATRIX.md`
10. `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`

Then inspect the complete repository tree and the actual source files. Do not infer implementation completion from documentation or folder names.

## Product identity
Gamefowl Farm Manager is an offline-first Android farm operations app. V1 includes bird registry, breeding/pairing, hatch/incubation, health/vaccination, feeding observations, inventory/stock, read-only reports, settings, and safe backup/restore. Finance is excluded from V1 and may be considered in a later release only after a separate approval.

## Technology direction
Kotlin, Jetpack Compose, Material 3, Room/SQLite, MVVM/UDF, repository/use-case boundaries, Coroutines/Flow, DataStore for preferences, and Burmese + English Android resources. Verify the actual Gradle configuration before changing versions or dependencies.

## Current repository status — 2026-11-30
This branch is a reconstruction workspace, not a release-ready application. It contains architecture/specification artifacts, a UI shell, domain invariants, localization resources, and a partial database migration slice. The complete Room v2 entities/DAOs/repositories are not yet integrated into this branch; Room v3 migration wiring, full feature implementations, complete backup/restore, full localization, and device QA remain outstanding. A migration SQL overlay and standalone verification artifacts do not equal a fully integrated Room database.

Latest branch head at time this file was authored: `bd2d098e46c59d11f89c61e3e75bd07ac5fbe867`. Always verify the imported branch head; this value is a historical checkpoint, not a permanent pin.

## Source of truth and conflict policy
- The approved specification files and verified source code in the imported branch are authoritative.
- If source and specification conflict, STOP the affected work, report the exact paths and evidence, and propose a minimal repair. Do not silently choose.
- Older v2 archives and handoff reports are historical evidence, not automatically canonical v3 source.
- Never invent missing files or mark placeholders as complete.
- Do not merge to the default branch, publish, deploy, rotate signing keys, or change external integrations.

## Required first response after import
Report:
1. imported repository and branch;
2. commit SHA actually loaded;
3. all required documents successfully read;
4. source tree summary;
5. missing/incomplete components;
6. proposed implementation sequence;
7. any access/import limitations.

Do not start broad code generation until this inventory is complete.
