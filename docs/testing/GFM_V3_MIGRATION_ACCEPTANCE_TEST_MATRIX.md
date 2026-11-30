# GFM v3 Migration Acceptance Test Matrix

**Status:** Test specification only. No migration implementation or execution is claimed.
**Date:** 2026-11-30
**Target:** Reconstructed v3, isolated from the preserved v2 baseline.
**Precondition:** Exact v3 source recovery remains incomplete. This matrix must be applied only after the v3 database/entity/repository set is made coherent and provenance-labelled.

## 1. Purpose

Define executable acceptance cases for the v2-to-v3 SQLite contract and Room runtime parity. Historical handoff claims (14/14 Python probes) are not substitutes for these tests, and passing Python tests alone does not prove Room migration correctness.

## 2. Required fixtures

- A pristine v2 database created from the exact v2 schema and populated with representative farm, bird, correction-case, hatch, inventory, and audit rows.
- An approved C-07 correction case whose reserved successor event is absent.
- An approved C-07 case with a correct successor already present.
- An approved C-07 case whose reserved event ID is occupied by conflicting data.
- Hatch source lots with known capacities, active and inactive cycles, and assignments/outcomes at boundary quantities.
- Unrelated sentinel trigger and view objects with stable definitions.
- Row-count and primary-key snapshots captured before migration.

All fixture SQL and expected schema snapshots must be version-controlled and checksummed.

## 3. Migration test matrix

| ID | Scenario | Expected result |
|---|---|---|
| MIG-01 | Migrate pristine v2 database | v3 schema installed; all user rows preserved |
| MIG-02 | Valid APPROVED C-07 case has no successor | Exactly one successor backfilled from immutable case fields |
| MIG-03 | Repeat migration/recovery routine where supported | No duplicate successor; no unintended row changes |
| MIG-04 | Correct successor already exists | Existing row retained unchanged |
| MIG-05 | Reserved successor ID contains conflicting event | Migration fails closed; no partial schema/data mutation |
| MIG-06 | Unrelated sentinel trigger/view exists | Both remain present and definition-identical |
| MIG-07 | Stale GFM-owned trigger/view exists | Only explicitly owned objects are replaced |
| MIG-08 | Inject failure during C-07 backfill | Transaction rolls back; v2 state remains recoverable |
| MIG-09 | Foreign-key check after migration | `PRAGMA foreign_key_check` returns zero rows |
| MIG-10 | Compare pre/post user table primary-key sets | No user record silently deleted or re-keyed |
| C07-01 | Approve correction through repository | One and only one successor event is created |
| C07-02 | Approve through direct SQL (where contract permits) | Database invariants still hold |
| C07-03 | Successor creation violates a required constraint | Case approval and audit writes roll back atomically |
| C07-04 | Attempt to alter resolved correction case | Immutable/resolved-state rule rejects change |
| HAT-01 | Insert assignment beyond source-lot capacity | Rejected |
| HAT-02 | Update assignment so aggregate exceeds capacity | Rejected |
| HAT-03 | Insert outcome beyond assigned quantity | Rejected |
| HAT-04 | Update outcome so aggregate exceeds assigned quantity | Rejected |
| HAT-05 | Assign to inactive/non-assignable cycle | Rejected |
| C10-01 | Reversal lacks required roles or positive quantity | Rejected |
| C10-02 | Actor/approver/verifier IDs collide | Rejected |
| C10-03 | Offline single-operator mode cannot establish independent verification | Restricted reversal remains disabled or explicitly marked unverified |

## 4. Room parity matrix

Run equivalent cases against the actual Room database, not only raw SQLite:

1. Fresh Room database creation at the target version.
2. v1 → v2 → v3 migration using the exported v1 fixture and exact v2/v3 schemas.
3. Direct v2 → v3 migration.
4. Verify Room's generated schema snapshot against the intended schema contract.
5. Verify migration transaction rollback with an injected failure.
6. Verify DAO/repository approval creates exactly one C-07 successor.
7. Verify Room database reopen preserves migrated rows and constraints.
8. Run instrumentation on a real emulator/device; source compilation is not a runtime pass.

## 5. Evidence required for each pass

Store:
- test identifier and exact command/device/API level;
- source commit SHA and schema/fixture SHA-256;
- database version before and after;
- assertion output;
- before/after row counts and primary-key snapshots;
- foreign-key check output;
- Room schema export diff;
- failure logs for negative cases.

A test is **NOT RUN** if only its source compiles. A historical report is not a current pass. A Python SQLite pass must be labelled Python/SQLite, not Room/Android.

## 6. Implementation constraints

- Do not use destructive migration fallback.
- Do not drop objects outside the explicit GFM-owned inventory.
- Make migration atomic.
- Fail closed on a conflicting reserved C-07 successor ID.
- Use the immutable original correction reason for the successor event; keep reviewer note in review/audit metadata.
- Make the database trigger the sole C-07 successor writer if that is the chosen v3 contract; remove the v2 repository's duplicate insert in the same reconstruction change.
- Do not represent three distinct ID strings as proof of three distinct people or proof of physical stock verification.
- Preserve v2 source and test evidence unchanged.

## 7. Exit criteria

The migration is not accepted until MIG-01..10, C07-01..04, HAT-01..05, C10-01..03, and Room parity cases are executed with retained evidence. Any unsupported control must be disabled or explicitly scoped down; it must not be reported as secure.

## 8. Current limitations

- The uploaded v2 archive was available in the previous execution context but is not mounted in the current filesystem session.
- Dropbox's current handoff folder contains partial v3 source text files; the manifest marks missing and inexact files. Exact Room database, entity, repository, schema snapshot, and v3 SQL files have not been recovered as a coherent set.
- Android SDK/ADB and a runnable Android build environment are not currently verified in this session.
