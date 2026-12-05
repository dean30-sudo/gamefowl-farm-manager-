# GFM — AI Studio Completion Phases

The controlling instructions are in `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`. Use these prompts one phase at a time if the coding environment needs smaller tasks. The project owner has authorized continued completion work; do not stop after Phase 0.

## Phase 0 — Import and source verification (no edits)
"Verify repository `dean30-sudo/gamefowl-farm-manager-`, branch `feature/gfm-v3-room-migration-integration`, and exact imported commit SHA. Read AI_STUDIO_START_HERE.md and AI_STUDIO_FINAL_COMPLETION_PROMPT.md. Confirm `recovered-v2.0.2/` is the actual Android Gradle root. Distinguish the recovered app from repository-root scaffold placeholders. Inspect Room v5, migrations 1→2→3→4→5, source tree, current schema exports, navigation, feature screens, tests, and open security gates. Report only verified facts, then continue to Phase 1."

## Phase 1 — Build and Room migration parity
"From `recovered-v2.0.2/`, provision the documented toolchain, run all Python source/SQLite/migration/overlay/integer-ledger suites, then run a clean Gradle build and assemble Android tests. Review and commit Room schema snapshots. Add and execute actual Room instrumentation for populated v2→v5 and v1→v5 migrations, direct upgrade, rollback, C-07 backfill/conflict, stock and Hatch constraints, row preservation, foreign keys and reopen. Do not treat SQLite tests or test-source compilation as Room runtime passes."

## Phase 2 — Security gates and data integrity
"Review C-07, C-10, operator sessions, farm isolation, stock movements, feed issue idempotency, and attachment handling. Keep C-10 posting disabled at UI/repository/database layers unless the product-owner-approved independent actor authentication/re-authentication design is actually implemented. Preserve historical rows. Add adversarial and concurrency tests. Do not claim local IDs prove distinct humans. Do not implement backup cryptography with unapproved KDF/library/parameters."

## Phase 3 — Complete approved workflows
"Inspect navigation and wire all in-scope workflows to real persistence: Home, Birds, Breeding/Pairing, aggregate Egg/Hatch, Health/Vaccination, Feeding observations, explicit feed stock issue, Inventory/Stock, read-only Reports and Settings. Ensure Feeding and Settings are reachable as distinct workflows if required by the approved spec. No fake data, placeholder buttons, per-egg CRUD or inferred parentage."

## Phase 4 — Backup/restore
"Implement versioned encrypted backup and safe staged restore only after the cryptographic library, KDF, parameters, passphrase UX and lost-credential policy have explicit approval. Validate manifest, archive paths, sizes, checksums, database schema, foreign keys and attachments before activation. Keep a pre-restore recovery copy and prove rollback. If approval is missing, retain a clear disabled state and provide the exact decision request; do not claim backup is complete."

## Phase 5 — Localization, accessibility and UX
"Complete Burmese/English resource parity for all labels, forms, validation, dialogs, notifications, empty/loading/error/retry states and content descriptions. Run supported-device UI checks for Burmese typography, layout, TalkBack, keyboard, touch targets, focus and contrast. Provide screenshots and Compose/UI tests. Do not claim accessibility or premium UX without runtime evidence."

## Phase 6 — Final QA and release-candidate handoff
"Run all available source guards, Python SQLite suites, JVM tests, Room migration/instrumentation tests, Compose/UI tests, static/security checks and a clean Android build. Review generated schemas and data-preservation evidence. Build a debug APK only if the environment succeeds; inspect package/version/SDK/signature/size/SHA-256. Release signing remains owner-controlled. Produce the acceptance matrix, changed-file list, commit SHA, logs, screenshots, APK metadata and all remaining blockers. Keep the branch unmerged and do not publish."

## Required report after every phase
- Objective and scope
- Source branch and exact base/head commit
- Files added/modified and reason
- Acceptance criteria covered
- Commands run and exact results
- Tests PASS / FAIL / NOT RUN (with reason)
- Build result and inspected artifacts
- Data migration/compatibility impact
- Remaining risks, approval gates and next phase
