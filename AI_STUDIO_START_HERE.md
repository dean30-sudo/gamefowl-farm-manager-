# Gamefowl Farm Manager — AI Studio Start Here

**Purpose:** Entry point for Google AI Studio or another coding agent continuing the existing GFM Android app.

## Mandatory source identity

- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Development branch: `feature/gfm-v3-room-migration-integration`
- Draft PR: `https://github.com/dean30-sudo/gamefowl-farm-manager-/pull/3`
- Android Gradle project root: **`recovered-v2.0.2/`**
- Verify the live branch head SHA in GitHub and report it before editing.
- The repository-root `app/`, `core/`, `data/`, `domain/`, and `feature/` trees are an earlier architecture scaffold with placeholder files. They are not the active Android app. Do not build from or merge these scaffold folders into the recovered app without a reviewed migration plan.
- Run Gradle commands after changing directory to `recovered-v2.0.2/`.

## Read order (mandatory)

1. `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`
2. `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`
3. `AI_STUDIO_NO_ZIP_TRANSFER.md`
4. `docs/architecture/GFM_V1_FEATURE_ACCEPTANCE_SPEC.md`
5. `docs/ui/GFM_V1_PREMIUM_UI_SPEC.md`
6. `docs/architecture/OFFLINE_LOCALIZATION_BACKUP_SPEC.md`
7. `docs/architecture/GFM_V3_RECONSTRUCTION_PLAN_AND_INTEGRATION_RISKS.md`
8. `docs/architecture/GFM_V3_SOURCE_RECOVERY_GATE.md`
9. `docs/testing/GFM_V3_MIGRATION_ACCEPTANCE_TEST_MATRIX.md`
10. `recovered-v2.0.2/README.md`
11. `recovered-v2.0.2/PROJECT_HANDOVER.md`
12. `recovered-v2.0.2/GFM_V3_ROOM_MIGRATION_INTEGRATION.md`
13. `recovered-v2.0.2/ARCHITECTURE_IMPLEMENTATION_PLAN_2026-11-30.md`

Inspect the actual source files after reading these documents. Documentation and folder names do not prove implementation.

## Product identity and scope

GFM is an offline-first Android farm operations app. V1 includes Home, Birds, Breeding/Pairing, aggregate Egg/Hatch, Health/Vaccination, Feeding observations, Inventory/Stock, read-only Reports, Settings and safe Backup/Restore. Finance, stock transfers, cloud sync/accounts/subscriptions/billing, per-egg CRUD and animal-harm/cockfighting-performance optimization are excluded.

Technology direction: Kotlin, Jetpack Compose, Material 3, Room/SQLite, Hilt/KSP, Navigation Compose, MVVM/UDF and Coroutines/Flow. DataStore is for preferences only.

## Current implementation status

The active app under `recovered-v2.0.2/` is a reconstructed successor based on the recovered Room v2.0.2 source. It currently declares Room schema version 5 and includes integer stock, explicit feed issue, aggregate Hatch→Bird provenance and migrations 1→2→3→4→5. It is not represented as a byte-for-byte recovered historical v3 source set.

Known gates:
- Room schema 2.json is tracked; generate, review and retain the required target/intermediate schema exports.
- Full populated Room v2→v5 migration execution on an emulator/device is still required.
- The active C-10 reversal implementation uses distinct local membership IDs and evidence metadata, but local IDs do not prove distinct humans. Keep posting disabled unless the product-owner security gate is approved and enforceable.
- Backup/Restore is not a completed feature. Encryption/KDF/passphrase-loss decisions remain approval gates.
- Burmese/English resource folders exist, but full string parity, accessibility and runtime layout verification remain outstanding.
- Review actual navigation for separate Feeding and Settings routes and complete all approved workflows.
- Latest GitHub Actions failures had runner ID 0, empty steps and no downloadable logs; they do not identify a source-level test failure.

## Source and conflict policy

- Preserve uploaded v2.0.2 archives and historical records unchanged.
- Treat current branch source plus approved product requirements as the implementation basis.
- If source conflicts with a security-sensitive or unresolved decision, stop only the affected feature, keep it fail-closed, and report the exact approval needed. Continue all unrelated work.
- Do not invent missing source, silently downgrade schema, discard rows, or use destructive Room migration fallback.
- Do not change app identity, signing, release credentials, default branch, deployment or external integrations.

## Required first response after import

Report the exact repository, branch and commit SHA; confirm this file and the final completion prompt were read; identify `recovered-v2.0.2/` as the app root; and list any import limitations. Then proceed with the completion work described in `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`. Do not stop at an audit-only report.
