# GFM — Current Project Handover

## Objective

Continue the existing Gamefowl Farm Manager Android app to a verified release candidate. This is not a greenfield rewrite. Work only on the development branch and preserve the recovered source and all historical data.

## Active source

- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Branch: `feature/gfm-v3-room-migration-integration`
- Draft PR: https://github.com/dean30-sudo/gamefowl-farm-manager-/pull/3
- Android Gradle root: this directory (`recovered-v2.0.2/`).
- The repository-root app/module folders are a prior scaffold and are not the active Android source.
- This is a reconstructed successor based on the recovered Room v2.0.2 source, not a byte-for-byte recovery of a historical final v3 source tree.

## Implemented

- Room schema v5 with explicit migrations 1→2→3→4→5.
- Integer stock ledger with exact scaled-unit conversion, append-only movements and derived balances.
- Explicit feed consumption action separated from observation-only feeding.
- Aggregate Hatch assignments/outcomes, post-hatch mortality and Bird source provenance.
- C-07 database-owned successor-event logic and audit records.
- Farm/operator session checks and multiple source-level/SQLite/Android instrumentation test suites.

## Important verification boundary

The current feature-branch head has not received a verified Gradle build or complete Room migration/device test result in this session. Recent GitHub Actions jobs ended before runner assignment, with no steps or downloadable logs. Do not treat these empty-step failures as proof of a source failure.

The uploaded v2.0.2 baseline was independently checked: the SQL contract generator completed and Python SQLite tests passed 14/14. Those results do not prove the newer Room v5 source compiles or migrates correctly.

Only `app/schemas/.../2.json` is currently tracked under this source tree. Generate and review the required Room schema snapshots. Execute the full populated Room v2→v5 chain and fresh v5 creation on an Android emulator/device.

## Security and product-owner gates

- V3 stock reversal (called C-10 in branch source documents) captures physical evidence, but three local account IDs do not prove three distinct people. New posting is now blocked at UI, repository and SQLite trigger layers pending explicit product-owner approval of independent actor enrollment, credential verification and re-authentication. Existing reversal history remains readable. This is separate from the user-defined C10 multi-owner requirement, which the owner has marked complete.
- Backup/Restore is not complete. The encryption/KDF/library/parameters, lost-passphrase policy, staged validation, atomic activation and rollback require an approved design and runtime tests. Do not invent cryptographic settings.
- Dedicated Feeding and Settings routes have now been implemented and are reachable from Home/More navigation. The Feeding workflow now has 35 paired Burmese/English resources for its labels, warnings, validation feedback and history. Full-app resource parity, accessibility, empty/loading/error states and device workflows remain to be verified.
- Debug APK is not release-signed. Release signing remains under the owner's control.

## Implementation update — 2026-12-06

- Feeding now has a dedicated `more/feeding` route, Home quick-launch action and More-screen entry; it opens Inventory on the Feed Rations tab (index 2).
- Settings now has a dedicated `more/settings` route and screen, separated from the More module hub.
- New V3 reversal posting is fail-closed at UI, repository and SQLite layers; the inactive entry form/evidence picker were removed and existing reversal records are preserved.
- Added an instrumentation test for the fresh-database SQLite reversal gate and made test databases use the same Room factory callbacks as production. Added static source guards for route reachability, fail-closed posting and Burmese/English Feeding resource parity. The v3→v4 reversal fixture is now explicitly named as historical migration coverage.
- Build/runtime tests have deliberately not been run yet, per owner instruction. The new instrumentation and source guards are authored but unexecuted; source changes must be compile- and runtime-verified later.


## Acceptance snapshot — 2026-12-06

| Area | Status | Evidence boundary |
|---|---|---|
| Feeding navigation and Home quick launch | PARTIAL | Dedicated route opens Feed Rations tab; source wiring checked, build/runtime not run |
| Dedicated Settings route | PARTIAL | Settings extracted from More hub and routed separately; runtime not run |
| Feeding Burmese/English UI | PARTIAL | 35 paired resource keys added and statically matched; other screens and runtime rendering remain |
| V3 stock reversal posting | BLOCKED | UI, repository and SQLite fail-closed gate added; owner identity/re-authentication approval still required |
| Backup/Restore | BLOCKED | Remains unavailable pending approved cryptography/KDF/library and passphrase-loss policy |
| Room migrations and schema snapshots | PARTIAL | Migration/test source exists; current-head migration execution and v3-v5 snapshots remain unverified |
| Full v1→v5 populated migration | NOT RUN | Not yet executed on emulator/device |
| Build, instrumentation, emulator/runtime, APK | NOT RUN | Deliberately deferred until the owner requests build/runtime testing |
| C7 and user-defined C10 multi-owner support | COMPLETE (owner-confirmed) | Not reopened in this work; distinct from branch-doc V3 stock-reversal gate |

## Required next steps

1. Verify imported branch and exact commit SHA.
2. Run all Python source/SQLite/migration/overlay/integer-ledger suites.
3. Generate and review Room schema exports.
4. Add and execute complete Room v2→v5 and v1→v5 instrumentation with populated fixtures, rollback and data-preservation checks.
5. Resolve or safely gate C-10 and Backup/Restore approval requirements.
6. Complete approved UI/navigation, localization and accessibility work.
7. Run clean Gradle build, emulator workflows and final APK inspection.
8. Produce an evidence-backed acceptance matrix and AI Studio handoff. Keep PR #3 draft; do not merge or publish without approval.

See repository-root `AI_STUDIO_FINAL_COMPLETION_PROMPT.md` for the controlling execution checklist.
