# GFM V1 Feature Acceptance Specification

Status: implementation contract; not a claim of feature completion.
Scope: offline Android app, Burmese and English, no Finance in V1.

## 1. Bird registry
- Create, view, edit and archive bird profiles with stable IDs and farm ownership.
- Required identity fields are validated; ring/band identifiers are unique within a farm when present.
- Status changes are recorded as events; corrections preserve original events and require a reason.
- List filters and search must handle active, deceased, sold/transferred and archived records without conflating them.
- Acceptance: duplicate identifiers are rejected; status history remains inspectable; deleting a bird cannot silently orphan breeding, health or hatch references.

## 2. Breeding and pairing
- Pairing references two eligible birds and records start/end dates, status and notes.
- Prevent self-pairing and invalid overlapping active pairings for the same bird unless explicitly modelled as a supported exception.
- Pairing history is retained when ended.
- Acceptance: invalid date ranges and ineligible birds are rejected transactionally; related bird profiles show correct pairing history.

## 3. Hatch and incubation
- Hatch batch -> incubation cycle -> source lot -> assignment -> outcome.
- Assignment quantity must be positive and cannot exceed available source-lot capacity.
- Outcomes are aggregate categories, each nonnegative; total outcomes cannot exceed assigned quantity.
- Cycle must be in an eligible ACTIVE/LOCKDOWN state for assignment/outcome writes.
- Managed chick creation is an explicit user action, never an implicit side effect of entering aggregate counts.
- Legacy cohorts remain distinguishable from aggregate batches; no per-egg CRUD in V1.
- Acceptance: exact capacity boundary succeeds; capacity +1 fails; concurrent assignments cannot over-allocate; invalid outcome totals fail atomically.

## 4. Health and vaccination
- Health events reference a bird and include event type, date, notes and optional treatment/vaccine details.
- Vaccination records support product, administered date, next-due date and responsible person where supplied.
- Date validation and history preservation are mandatory.
- Acceptance: records remain linked after bird status changes; list filters and due reminders use local date policy documented by the app.

## 5. Feeding observations
- Record feeding observations by date, bird/group and feed description/quantity when supplied.
- Feeding observations do not automatically deduct inventory.
- Acceptance: creating or editing a feeding record never changes stock ledger or derived stock balance.

## 6. Inventory and stock
- Every stock change is represented by an append-only movement entry with item, quantity, direction/type, timestamp, actor and reason.
- Current balance is derived from movements; do not maintain an independently editable balance.
- Reversal is a linked compensating movement; never rewrite/delete the original movement.
- Restricted reversal must fail closed unless distinct eligible actors and durable physical verification evidence can be enforced. Distinct ID strings alone are insufficient proof of distinct people.
- Acceptance: movement ledger recomputes to displayed balance; duplicate submission is idempotently blocked; reversal cannot exceed eligible remaining quantity; unauthorized/offline single-actor reversal is unavailable.

## 7. Reports
- Reports are read-only projections of validated operational records.
- KPI labels must distinguish aggregate hatch data from legacy per-egg/cohort data.
- Acceptance: no report action mutates operational tables; totals reconcile with source records.

## 8. Settings and backup
- Settings persist language and non-business preferences separately from Room business records.
- Backup/restore contract is specified in OFFLINE_LOCALIZATION_BACKUP_SPEC.md.
- Acceptance: corrupt, unsupported or incomplete backup is rejected before live data replacement.

## 9. Cross-cutting rules
- Room is the operational source of truth.
- Business writes pass through use cases/repositories and transactions; Compose screens never access DAOs directly.
- Preserve audit/event history; do not silently overwrite.
- Explicit Loading, Empty, Content and Error states.
- Burmese/English user-facing text must come from resources.
- All destructive actions require clear confirmation and explain their impact.
