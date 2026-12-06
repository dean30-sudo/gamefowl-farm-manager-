# GFM Room v2 → v5 migration, integer stock ledger and canonical hatch linkage — isolated reconstruction

**Base:** `fix/gfm-v2.0.2-active-session-context`  
**Branch:** `feature/gfm-v3-room-migration-integration`  
**App version:** 2.0.2  
**Room schema:** v5  
**Status:** implementation committed on an isolated draft PR; current-head CI and emulator validation pending.

## Provenance and safety boundary

This branch is a reconstructed successor based on the recovered Room v2 source and exported schema v2. It is not claimed to be a byte-for-byte recovery of a historical final v3 source tree. The original Dropbox files and default GitHub branch are not modified. The draft PR remains unmerged.

## Room v3 integer stock ledger

- GfmDatabase registers the integer-ledger entities and exposes V3StockDao.
- GfmEntities defines item, lot, append-only movement and reversal-case records.
- GfmRepositories implements exact BigDecimal-to-integer base-unit conversion, active-operator authorization, farm/item/lot ownership checks, ISO date/time validation, expiry and quality checks, transactional writes, payload-hash idempotency and non-negative balance enforcement.
- SQLite stores quantities as INTEGER / Kotlin Long base units. Existing REAL-valued stock history is retained and is not silently converted.
- Inventory has a dedicated Integer Ledger v3 tab for item setup, lot setup, receipts, issues, adjustments, balances and movement history.
- Legacy REAL stock and movement screens remain historical/read-only; legacy stock writes fail closed.
- Feeding observations remain on legacy tables and do not automatically deduct from stock.
- Feed consumption now has a separate explicit action in the Feed Rations UI. The operator selects a v3 item categorized FEED, a lot, quantity and reference, then confirms an append-only STOCK_ISSUE movement with source type FEEDING. The repository checks active operator, item category, lot/item ownership, lot quality/expiry, exact unit scale, available balance and idempotency, and writes an audit log. Repeating the same idempotency key does not duplicate the movement or its audit event.
- The legacy feeding observation workflow remains observation-only and does not invoke the v3 issue method.

## C-10 evidence-backed reversal

The evidence-backed integer-ledger reversal schema and historical audit trail remain present, but new V3 reversal posting is now disabled at UI, repository and SQLite layers pending explicit product-owner security approval. The legacy REAL reversal path remains read-only.

1. The operator selects an eligible lot-linked outbound movement (STOCK_ISSUE, VACCINATION_USAGE or ADJUSTMENT_OUT).
2. The proposed reversal quantity must be positive and cannot exceed the original movement's unreversed quantity.
3. The entered physical count must exactly reconcile to the current lot ledger balance plus the proposed reversal quantity.
4. The initiator is the active session operator. A separate active FARM_OWNER/MANAGER approves, and a third distinct active farm member verifies the physical count.
5. The Android document picker requires a persisted content URI. The app computes SHA-256 from the selected file bytes, and the repository reopens and re-hashes the evidence before committing.
6. Evidence URI, SHA-256 and MIME type are stored in attachment metadata and the reversal case. Database guards require a persisted content:// URI, nonblank MIME type, matching attachment metadata, a 64-character hexadecimal evidence hash and a 64-character hexadecimal movement payload hash. Inspection time must be parseable, reason length must be at least eight characters, and the inspection method must be supported.
7. A database trigger creates the paired C10_REVERSAL_INBOUND movement atomically from the validated reversal case. The movement's ID, source, idempotency key, timestamp and payload hash must match the case.
8. Reversal cases, stock movements and C-10 evidence attachment metadata are append-only. The audit trail displays the reversal, physical count, parties, inspection details, evidence hash and an action to open the evidence.

**Human-verification limitation:** three distinct account IDs enforce separation of duties at the account level; they do not cryptographically prove three distinct human identities or prove that a physical count actually occurred. Real C-10 acceptance still requires an independently witnessed physical count, genuine evidence and authorized human sign-off.

## Migration and guards

- v2 → v3 adds the integer stock item, lot and movement tables without converting legacy REAL values.
- v3 → v4 adds the evidence-backed C-10 reversal case table, indexes, validation/append-only triggers and paired-movement trigger.
- v4 → v5 adds assignment-scoped post-hatch events and immutable Bird-to-incubation-assignment source links. Legacy `hatch_batches`, `chick_cohorts`, their count events and membership rows are preserved in place as read-only historical data; new writes are blocked.
- Guard installation runs on fresh database creation, migration and database reopen.
- Migration checks foreign-key integrity and fails closed on invalid state.
- The Room v5 schema JSON is configured as an Android test asset and the CI artifact path targets 5.json.

## Canonical Hatch → Chick → Bird flow (Room v5)

- Canonical source chain is `egg_collection_lots → incubation_assignments → hatch_outcomes`. No new `hatch_batches` rows are created.
- Positive hatched quantities come only from append-only `hatch_outcomes.hatched_count`. Post-hatch mortality and individual identification are separate negative append-only `hatch_chick_events` rows scoped to the same assignment. Each event carries a unique farm-scoped idempotency key and SHA-256 payload hash, so a retry cannot double-count a mortality/identification event and key reuse with a different payload is rejected.
- A user-created Bird is linked by `bird_hatch_source_links` to its exact incubation assignment. The transaction creates the Bird, initial status event, source link, identification count event and audit event atomically.
- The link has a unique farm-scoped idempotency key and SHA-256 payload hash. Same-key/same-payload replay returns the original Bird; same-key/different-payload replay is rejected.
- Only individually selected chicks create Bird rows. Pairing or egg collection context does not automatically create ParentageAssertion rows.
- Birds roster/detail displays each Bird's direct hatch-assignment provenance. Home Dashboard and Reports derive hatch rate from aggregate assignment quantities/outcomes and derive unidentified chicks from aggregate hatched counts plus append-only post-hatch deltas. They no longer read legacy hatch-batch/cohort totals.
- Health cases and vaccinations can target a live `HATCH_ASSIGNMENT` group while unidentified chicks remain. `health_subjects.assignment_id` is added in v5, with XOR validation and a unique assignment index; historical `CHICK_COHORT` health subjects remain readable.
- The v4 legacy hatch batch/cohort tables and historical links remain in place to avoid data loss. Database triggers block new inserts, updates and deletes in those legacy tables. They are not the active Hatch source of truth.

## Verification

The branch workflow runs source safety guards, SQLite contract suites, migration contract tests, full-v2 overlay tests, the integer-stock contract suite, Gradle/KSP build, JVM unit-test task, debug APK assembly and Android test APK assembly. A dependent Android emulator job runs connectedDebugAndroidTest.

Prior run #46584654237 checked an earlier commit: source safety guards passed and Android build/APK assembly passed, but one integer-stock Python assertion failed because the negative-balance trigger masked the movement-sign assertion. The fixture was corrected by seeding stock before exercising the sign guard.

The historical C-10 schema/migration contract tests cover valid reversal fixtures, distinct account IDs, owner/manager approval, quantity cap, physical-count reconciliation, evidence MIME mismatch, attachment immutability, orphan movement rejection and exact paired-movement payload binding. These fixture tests do not mean the current app permits new reversal posting. Current Room instrumentation now also checks the fail-closed database trigger on a fresh Room database.

**Latest status:** Room v5 hatch integration is committed on the feature branch. No CI run, generated Room v5 schema review, Gradle build or emulator migration result is yet verified for the latest head.

## Outstanding acceptance gates

- Current-head source/SQLite test suite passes.
- Current-head Android build and KSP-generated Room v5 schema are reviewed.
- Room v3→v4 and v4→v5 migration instrumentation and emulator assertions pass.
- Manual device validation covers evidence selection, persisted permission, hash re-check, role separation, physical count, audit trail and evidence opening.
- A real farm physical count and witnessed C-10 sign-off are completed by authorized people.
- Feeding-to-integer-ledger integration requires current-head CI/device verification; legacy REAL data reconciliation, backup/restore, full-app Burmese localization, accessibility, release signing and full product acceptance remain separate gates. Dedicated Feeding and Settings routes and Feeding resource localization have been added, but runtime rendering is not yet verified.

Do not merge this draft PR or mark the product release-ready until the applicable acceptance gates are verified.


---

## 2026-12-05 handoff correction — current acceptance gates

This addendum supersedes any earlier wording that could be read as declaring the app or C-10 release-ready.

### Current source checkpoint
- Latest reviewed code checkpoint before the handoff documentation refresh: `29508f0c0a9799453e59cec44c731de69b494145`.
- Feed issue retry logic was corrected: `issueFeedConsumption()` now checks the existing movement using the semantic payload before creating a new timestamp; exact retries return the original movement, and mismatched payloads are rejected. A source regression guard verifies the ordering.
- The current live branch head is newer because handoff documentation commits were added. Always verify the branch head in GitHub before import.

### C-10 status — implementation exists, approval does not
The integer-ledger C-10 reversal code records physical count, condition, inspection method/time, evidence URI/hash/MIME, initiator, approver, verifier, and creates a compensating movement atomically. However, the current branch still accepts three local membership IDs; this does not prove three distinct human beings or independent credential re-authentication.

The Notion Open Decisions Resolution and Architecture Decision Register retain local identity/C-10 as security approval gates. Therefore C-10 must not be described as independently verified or release-ready. The current source enforces the disabled state at UI, repository and SQLite layers. Re-enable posting only after the product owner explicitly approves and the source enforces actor enrollment, credential verification, re-authentication and role provisioning. Preserve historical data. Do not use ID separation alone as a security claim.

### Backup/Restore status
No complete backup/restore implementation is present in this source tree. The encrypted portable backup format, vetted cryptographic library/KDF parameters, passphrase-loss behavior, attachment packaging, staged restore, pre-restore snapshot, atomic activation and rollback are still outstanding. These cryptographic/security choices remain approval gates. A warning card or placeholder is not a backup feature.

### Schema and migration evidence
- Room database is version 5 and the migration chain is registered through 1→2→3→4→5.
- Only schema snapshot `2.json` is currently tracked in `app/schemas`. Generate, inspect and commit the necessary Room schema snapshots; do not rely solely on an unreviewed CI-generated artifact.
- Existing Android instrumentation sources include fresh-create checks, v1→2 migration cases and a custom v4→5 helper. They do not yet prove the full populated Room v2→v5 chain end-to-end.
- Full Android runtime migration, rollback, database reopen and UI/device verification remain NOT VERIFIED.

### CI evidence
The latest observed Actions run after the feed idempotency change was `47494785060`. Both build and source/SQLite jobs completed in seconds with runner ID 0, empty step arrays and no downloadable logs; instrumentation was skipped. This does not identify a source-level test failure or pass. Diagnose runner availability or execute the same commands in a working Android build environment.

### Current disposition
The branch is suitable for controlled AI Studio continuation, not a final release. Keep PR #3 Draft and unmerged. The controlling implementation checklist is the repository-root `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`.
