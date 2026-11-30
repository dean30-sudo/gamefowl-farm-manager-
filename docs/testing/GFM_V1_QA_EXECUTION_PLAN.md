# GFM V1 QA Execution Plan

Status: planned execution matrix. Historical SQLite results are not evidence that these tests have passed in the current reconstruction branch.

## Test layers
1. Pure Kotlin unit tests: validators, policies, use cases, mappers, date/quantity rules.
2. Room instrumentation: fresh create, schema validation, constraints, transactions and migrations.
3. Repository integration: transactional workflows and derived projections.
4. Compose UI: navigation, form validation, duplicate-submit prevention and state rendering.
5. Device acceptance: offline use, Burmese/English, accessibility, backup/restore and performance.

## Critical test suites
### Database and migration
- Fresh database matches exported Room schema.
- v1 -> v2 -> v3 migration preserves supported rows and relationships.
- Unsupported legacy data causes fail-closed migration without partial mutation.
- Migration failure is atomic; no destructive fallback.
- Trigger/view ownership is explicit; unrelated objects remain intact.
- PRAGMA foreign_key_check returns no rows.
- Room migration tests execute on emulator/device, not merely compile.

### C-07 status correction
- Unauthorized reviewer and self-approval rejected.
- Approved correction creates exactly one successor event.
- Successor event exactly matches reserved ID, farm, bird, status, reviewer, time, reason, correction flag and superseded source.
- Repository must not duplicate a database-owned successor event.
- Request payload, resolved case and generated event are immutable.
- Failure during approval rolls back state and event creation together.

### Hatch
- Positive assignment only; assignment within source capacity.
- Capacity boundary succeeds; boundary +1 fails.
- Concurrent assignment cannot over-allocate.
- Outcomes nonnegative and total <= assigned quantity.
- Ineligible cycle blocks assignment/outcome writes.
- Explicit chick creation creates only selected chicks and is transactionally linked.

### C-10 inventory reversal
- Original movement is immutable.
- Reversal is a linked compensating movement.
- Quantity cannot exceed eligible unreversed amount.
- Actor/approver/verifier authorization checked.
- Offline single-actor or unverifiable physical check fails closed.
- Audit record includes evidence references and reason when policy is enabled.

### Offline and backup
- Core workflows operate in airplane mode.
- No business data is stored only in DataStore.
- Backup round-trip, corruption, unsupported version and failed restore tests.
- Failed restore leaves original live DB byte/logical content unchanged.

### UI and localization
- Every screen has Loading/Empty/Content/Error states.
- Burmese/English strings present; no hard-coded user-facing strings.
- Small/large display and font scaling do not clip critical controls.
- TalkBack labels, touch targets and contrast pass review.
- Forms prevent duplicate writes and preserve recoverable input after errors.

## Release evidence required
- Test command, toolchain versions, commit SHA and full logs.
- Device/emulator model and Android API for instrumentation.
- Screenshots/video for UI and localization review.
- APK package/version/signing metadata and SHA-256.
- Separate statuses: PASS, FAIL, BLOCKED, NOT RUN. Compilation is not execution.
