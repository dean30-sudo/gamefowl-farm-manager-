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

The integer-ledger C-10 workflow is now implemented; the legacy REAL reversal path remains disabled.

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

Current C-10 contract tests cover valid reversal, distinct accounts, owner/manager approval, quantity cap, physical-count reconciliation, evidence MIME mismatch, attachment immutability, orphan movement rejection and exact paired-movement payload binding. Room instrumentation covers v3→v4 migration, valid C-10 case creation, orphan rejection, attachment immutability and foreign-key integrity.

**Latest status:** Room v5 hatch integration is committed on the feature branch. No CI run, generated Room v5 schema review, Gradle build or emulator migration result is yet verified for the latest head.

## Outstanding acceptance gates

- Current-head source/SQLite test suite passes.
- Current-head Android build and KSP-generated Room v5 schema are reviewed.
- Room v3→v4 and v4→v5 migration instrumentation and emulator assertions pass.
- Manual device validation covers evidence selection, persisted permission, hash re-check, role separation, physical count, audit trail and evidence opening.
- A real farm physical count and witnessed C-10 sign-off are completed by authorized people.
- Feeding-to-integer-ledger integration requires current-head CI/device verification; legacy REAL data reconciliation, backup/restore, Burmese localization, accessibility, release signing and full product acceptance remain separate gates.

Do not merge this draft PR or mark the product release-ready until the applicable acceptance gates are verified.
