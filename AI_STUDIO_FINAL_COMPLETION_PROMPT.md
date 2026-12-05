# GFM — Final Completion Handoff for Google AI Studio

**Purpose:** Continue the existing GFM Android project to a verified, handoff-ready release candidate. This is an implementation task, not a request for another audit-only report.

## 0. Exact source identity — verify before editing

- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Required branch: `feature/gfm-v3-room-migration-integration`
- Code checkpoint: `29508f0c0a9799453e59cec44c731de69b494145` (the feed idempotency fix and its source guard). Handoff documentation commits were added after this checkpoint. Import the live branch head shown by GitHub and report its exact SHA; do not assume this code checkpoint is still the branch head.
- Draft PR: `https://github.com/dean30-sudo/gamefowl-farm-manager-/pull/3`
- Actual Android Gradle project root: `recovered-v2.0.2/`
- Run Gradle commands from `recovered-v2.0.2/`, not the repository root.
- The repository-root `app/`, `core/`, `data/`, `domain/`, and `feature/` directories are an earlier architecture scaffold with placeholder files. They are not the active recovered Android app. Do not silently merge that scaffold into the working app.
- The uploaded `GFM_v2.0 (6).zip` / `(7).zip` packages are the recovered Room v2.0.2 baseline. The active branch is a reconstructed successor with Room v5 changes; it is not claimed to be a byte-for-byte recovered historical v3 source set.
- Verify the actual imported branch and SHA. If they differ, stop and report the mismatch before changing code.

## 1. Read first

Read these repository documents before editing:
1. `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`
2. `AI_STUDIO_START_HERE.md`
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

Use the current source and these requirements as evidence. Older audit reports are historical snapshots; do not treat them as current implementation truth.

## 2. Working rules

- Continue implementation. Do not stop after producing another audit or plan.
- Work only on the imported development branch or a separate AI Studio feature branch. Never merge to the default branch.
- Preserve all original uploads, historical records, and migration fixtures. No destructive migration fallback.
- Do not change applicationId, package identity, signing, release credentials, or product scope.
- No fabricated data, fake success, inert buttons, placeholder features presented as complete, or unsupported completion claims.
- Make small vertical changes, add tests, run them, inspect reports, and commit in coherent increments.
- If a decision is security-sensitive or marked as an approval gate, do not decide it unilaterally. Keep the feature disabled and report the exact owner decision required.
- Do not add Firebase, cloud sync, accounts, subscriptions, billing, ads, finance, stock transfers, per-egg CRUD, or animal-harm/cockfighting-performance features.
- Keep feeding observations separate from actual feed stock issue. An observation must never deduct stock.

## 3. Verified branch context and known work

The active source under `recovered-v2.0.2/` currently contains:
- Kotlin, Jetpack Compose, Material 3, Room, Hilt/KSP, Navigation Compose and Coroutines/Flow.
- Room database version 5 and registered migrations 1→2, 2→3, 3→4 and 4→5.
- Integer stock ledger using SQLite INTEGER / Kotlin Long base units and exact decimal conversion.
- Append-only stock movements, lot/item balances derived from movements, negative-balance and quality/expiry guards.
- Explicit feed stock issue action separate from observation-only feeding.
- Aggregate incubation assignment/outcome flow and assignment-linked chick mortality / Bird provenance.
- Session/farm/operator checks and C-07 database-owned successor-event logic.
- Burmese and English resource folders / locale configuration, but full string parity and runtime layout coverage are not yet proven.
- SQLite contract tests, source guards, migration contract tests and Android instrumentation test sources.

A feed-stock idempotency defect was fixed at the expected head: `issueFeedConsumption()` now checks an existing movement by the semantic business payload before creating a new timestamp, and returns the original movement on an exact retry. Its source regression guard was updated. Recheck this behavior; do not regress it.

## 4. Mandatory completion work

### A. Establish a reproducible build and schema baseline
1. Run the official toolchain provisioner/build instructions from `recovered-v2.0.2/`.
2. Verify Java, Gradle wrapper, AGP, Kotlin, KSP, Room and Android SDK versions.
3. Run:
   - `python3 tools/generate_v3_contract.py`
   - `python3 verification/recovered_v2_safety_guards_test.py`
   - `python3 verification/sqlite_contract_test.py`
   - `python3 verification/gfm_v3_migration_contract_test.py`
   - `python3 verification/gfm_v3_full_schema_overlay_test.py`
   - `python3 verification/gfm_v3_integer_stock_test.py`
   - `./gradlew --no-daemon clean testDebugUnitTest assembleDebug assembleAndroidTest`
4. Inspect generated Room schema exports. Only `2.json` is currently tracked in the active source folder; generate and review the target v5 schema and add the required intermediate snapshots/fixtures so the migration chain is reproducible. Do not merely upload an unreviewed generated file.
5. Check Room schema JSON against actual entities and every migration. Verify there is no schema drift, missing index, FK mismatch or untracked destructive change.

### B. Test the complete Room migration chain on Android
The existing instrumentation source does not yet prove the complete real Room chain. It includes fresh-create checks, v1→2 refusal/acceptance preflight and a custom v4→5 helper, but that is not equivalent to a populated Room v2→v5 migration.

Add and execute real Room instrumentation for:
- fresh v5 creation;
- v1→2→3→4→5 upgrade from a populated supported fixture;
- direct v2→3→4→5 upgrade;
- C-07 approved-case successor backfill, already-correct successor, conflicting reserved ID and rollback;
- v3→4 integer stock / reversal-case migration;
- v4→5 hatch event, Bird source-link and health assignment migration;
- preservation of all existing rows, IDs, unrelated objects and attachments;
- foreign-key check and database reopen;
- unsupported/invalid legacy state fails closed without data loss.

Run on an actual API-level emulator/device. Compiling the instrumentation source or running Python SQLite probes is NOT a Room runtime pass.

### C. Resolve C-10 safely — do not weaken the approval gate
The active branch has an integer-ledger reversal implementation with evidence metadata, three distinct local membership IDs and a paired compensating movement. However, the Notion decision records still mark local actor identity / C-10 as a security approval gate. Three account IDs do not prove three distinct humans; the current local session/operator model does not by itself prove independent re-authentication.

Therefore:
- Do not describe C-10 as independently verified or release-ready.
- Keep C-10 posting disabled unless the product owner has approved a defensible local actor enrollment, credential verification, re-authentication and role-provisioning design.
- If that design is not approved and implemented, add/retain fail-closed enforcement at UI, repository and database layers for the v3 reversal case too. Preserve historical reversal data; do not delete or rewrite it.
- Keep the physical count, condition, inspection time/method, evidence hash and audit details as required evidence fields for any future approved workflow.
- Add tests proving unauthorized, stale, duplicate, mismatched, reused, and insufficiently separated actors cannot post.
- State the offline limitation plainly: local accounts alone cannot cryptographically prove distinct human identities.

### D. Backup and restore
Backup/restore is not currently a working feature. Implement only within the approved security design:
- versioned archive manifest, database snapshot and all referenced attachments;
- authenticated encryption (AEAD such as AES-256-GCM or reviewed equivalent);
- portable passphrase-derived key using an approved vetted KDF/library; prefer Argon2id, or use an approved PBKDF2-HMAC-SHA-256 fallback only after security review and benchmarking;
- unique cryptographically random salt and nonce per backup;
- authenticated manifest/payload, checksums, format/schema version and attachment references;
- no plaintext credentials, keys, signing material or secrets in the archive/logs;
- staged restore, path traversal/duplicate/oversize/corruption checks, temporary DB integrity/FK validation, supported migrations, explicit confirmation, pre-restore recovery copy, atomic/journaled activation and rollback.
Do not invent cryptographic parameters or claim security review. If the library/KDF/parameters/passphrase-loss policy remain unapproved, leave export/restore disabled and report the exact approval decision required.

### E. Complete product workflows and navigation
Inspect the actual navigation and every feature screen. Complete the approved V1 workflows with real persistence:
- Home/dashboard
- Birds and status history/corrections
- Breeding/pairing with same-farm, sex/role, overlap and concurrency validation
- Aggregate egg collection, incubation assignment and outcomes
- Hatch mortality and explicit chick-to-Bird identification/provenance
- Health and vaccination for Birds and eligible unidentified assignment chicks
- Separate Feeding schedule/observation and explicit stock issue
- Inventory items/lots, receipts/issues/adjustments, movement history and derived balances
- Read-only Reports
- Settings and operator/language preferences
- Backup/restore only when the security gate is approved

No per-egg CRUD. Do not silently infer parentage from pairing or hatch context. No editable report totals. Check whether Feeding and Settings are separate reachable routes; do not treat a combined label or warning card as a completed screen.

### F. Localization, accessibility and UX
- Extract every user-facing label, hint, validation, dialog, notification, empty/loading/error/retry state and content description into Android resources.
- Provide Burmese and English parity; keep persisted enum keys language-neutral.
- Verify Burmese font rendering, line wrapping, dates/numbers, plural rules, keyboard and TalkBack.
- Add accessible labels, touch targets, focus order, contrast and error announcements.
- Verify each screen's loading, empty, content, error and retry states.
- Provide screenshots from supported emulator/device sizes for every major workflow.
- Do not claim premium UI/accessibility/localization complete without runtime evidence.

### G. Security, data integrity and performance
- Review exported components, manifest permissions, local file/URI access, backup exclusions and logs.
- Verify farm scoping at database and repository layers.
- Verify active operator checks for every mutation and stale-session rejection.
- Verify idempotency, transaction rollback, concurrent capacity/stock operations, overflow-safe sums and append-only history.
- Verify stock quantities never use floating point in the new ledger.
- Reports remain read-only.
- Keep old REAL-valued history intact; never silently convert or discard it.
- Profile startup, large lists, report queries and backup/restore memory use.

## 5. Required output and definition of done

Do not call the project final merely because Gradle compiles. Produce:
1. exact repository, branch and final commit SHA;
2. changed-file list and concise rationale;
3. feature acceptance matrix: COMPLETE / PARTIAL / BLOCKED / NOT RUN;
4. Room schema versions, migration chain, snapshots and data-preservation evidence;
5. test commands, environment versions, logs and actual assertion counts;
6. emulator/device API level, screenshots and workflow results;
7. debug APK metadata and SHA-256 only if an APK was actually built;
8. explicit release-signing boundary (debug APK is not release-signed);
9. outstanding product-owner/security decisions;
10. AI Studio changes as a reviewable branch/diff. Do not merge or publish.

### Current known CI limitation
The latest GitHub Actions run observed before this handoff failed within seconds, with runner ID 0, empty step arrays and no downloadable logs. This does not identify a source-code test failure. Diagnose Actions runner availability or run the same checks in a working Android build environment; never report those empty-step failures as evidence that the source tests themselves failed.

## 6. Execution instruction

Start with a concise import/source verification, then immediately proceed through the mandatory completion work in dependency order. Do not stop after the inventory. Do not ask the owner to repeat requirements already in these files. If an approval gate blocks a security feature, implement the safe disabled state, complete the remaining non-gated work, and list the exact approval needed. Keep all original source and the default branch unchanged.
