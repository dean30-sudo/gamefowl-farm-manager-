# Gamefowl Farm Manager v2.0.2 — Reconstructed Room v5 successor

This directory is the active Android Gradle project for the GFM development branch. Run all Gradle commands from this directory. The repository-root `app/`, `core/`, `data/`, `domain/` and `feature/` directories are an earlier architecture scaffold, not the active application.

## Source identity

- Development branch: `feature/gfm-v3-room-migration-integration`
- Draft PR: https://github.com/dean30-sudo/gamefowl-farm-manager-/pull/3
- Source baseline: recovered GFM v2.0.2 Room source.
- Current source: reconstructed successor with Room schema version 5. It is not claimed to be a byte-for-byte recovered historical v3 source tree.
- Original uploaded archives and the default GitHub branch remain unchanged.

## Implemented source areas

- Kotlin, Jetpack Compose, Material 3, Hilt/KSP, Navigation Compose and Coroutines/Flow.
- Room v5 with explicit migration chain 1→2→3→4→5 and no destructive fallback.
- Integer stock ledger using SQLite INTEGER / Kotlin Long base units; legacy REAL history is preserved.
- Explicit feed stock issue is separate from feeding observations.
- Aggregate incubation assignments/outcomes and assignment-linked chick mortality/Bird provenance.
- Farm/operator session validation, C-07 database-owned successor creation and audit history.
- Burmese/English locale configuration and resource folders; complete resource parity and runtime checks are not yet proven.

## Current validation state

- Uploaded Room v2.0.2 baseline: v3 SQL generator executed and Python SQLite contract suite passed 14/14 in the current session. This validates the uploaded baseline contract only, not every later branch change.
- Feature-branch source/SQLite suites: CI workflow exists, but recent runs failed before assigning a runner (runner ID 0, empty steps, no downloadable logs). These runs do not establish source-test failures or passes.
- Current Room v5 schema export: only schema 2.json is currently tracked. Generate, inspect and commit the required schema exports.
- Full populated Room v2→v5 migration execution on an Android emulator/device: NOT VERIFIED.
- Gradle build of the current feature-branch head: NOT VERIFIED in this session.
- JVM/Room/UI/device/accessibility tests: inspect actual reports; do not infer execution from test-source compilation.

## Release and security gates

- V3 stock reversal (labelled C-10 in branch documentation) retains its evidence schema and historical audit trail, but new posting is now blocked at UI, repository and SQLite layers. Local actor IDs do not prove distinct humans; owner approval of independent identity, credential verification and re-authentication is still required. This is separate from the owner-confirmed C10 multi-owner requirement.
- Backup/Restore is not a completed feature. Encryption library, KDF parameters, passphrase-loss behavior, staging, rollback and runtime tests remain required; security-sensitive choices require approval.
- Dedicated Feeding and Settings routes are implemented. The Feeding workflow has paired Burmese/English resources for its labels, stages, warnings and feedback. Full-app Burmese/English parity, accessibility, runtime UI, migration parity and final product acceptance remain outstanding.
- The APK previously delivered with the recovered v2.0.2 baseline is debug-signed and is not a release artifact. Do not reuse it as evidence of a current Room v5 build.

See `GFM_V3_ROOM_MIGRATION_INTEGRATION.md`, `PROJECT_HANDOVER.md` and the repository-root `AI_STUDIO_FINAL_COMPLETION_PROMPT.md` for current handoff requirements.
