# GFM Room v2 → v4 migration and integer stock ledger — isolated reconstruction

**Base:** `fix/gfm-v2.0.2-active-session-context`  
**Branch:** `feature/gfm-v3-room-migration-integration`  
**App version:** 2.0.2  
**Room schema:** v4  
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
- Guard installation runs on fresh database creation, migration and database reopen.
- Migration checks foreign-key integrity and fails closed on invalid state.
- The Room v4 schema JSON is configured as an Android test asset and the CI artifact path targets 4.json.

## Verification

The branch workflow runs source safety guards, SQLite contract suites, migration contract tests, full-v2 overlay tests, the integer-stock contract suite, Gradle/KSP build, JVM unit-test task, debug APK assembly and Android test APK assembly. A dependent Android emulator job runs connectedDebugAndroidTest.

Prior run #46584654237 checked an earlier commit: source safety guards passed and Android build/APK assembly passed, but one integer-stock Python assertion failed because the negative-balance trigger masked the movement-sign assertion. The fixture was corrected by seeding stock before exercising the sign guard.

Current C-10 contract tests cover valid reversal, distinct accounts, owner/manager approval, quantity cap, physical-count reconciliation, evidence MIME mismatch, attachment immutability, orphan movement rejection and exact paired-movement payload binding. Room instrumentation covers v3→v4 migration, valid C-10 case creation, orphan rejection, attachment immutability and foreign-key integrity.

**Latest status:** workflow run #46590263126 for the current C-10 validation updates is queued. No passing current-head CI, generated Room v4 schema review or emulator migration result is claimed until the corresponding run completes.

## Outstanding acceptance gates

- Current-head source/SQLite test suite passes.
- Current-head Android build and KSP-generated Room v4 schema are reviewed.
- Room v3→v4 migration instrumentation and emulator assertions pass.
- Manual device validation covers evidence selection, persisted permission, hash re-check, role separation, physical count, audit trail and evidence opening.
- A real farm physical count and witnessed C-10 sign-off are completed by authorized people.
- Feeding-to-integer-ledger integration, legacy REAL data reconciliation, backup/restore, Burmese localization, accessibility, release signing and full product acceptance remain separate gates.

Do not merge this draft PR or mark the product release-ready until the applicable acceptance gates are verified.
