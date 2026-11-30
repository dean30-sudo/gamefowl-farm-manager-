# GFM V1 Premium UI/UX Specification

Status: design and acceptance contract; no visual implementation is claimed by this document.
Platform: Android, Jetpack Compose, Material 3. Visual direction: premium editorial field journal combined with an efficient farm operations dashboard.

## Design system
- Core palette: forest green #173B32, deep green #10231F, ivory #F6F4EE, sage neutrals and restrained brass #C6A66B.
- Use semantic color roles for success, warning, destructive and informational states; do not use color alone to convey meaning.
- Typography: clear editorial hierarchy, readable numeric data, scalable text.
- Layout: consistent spacing, calm surfaces, restrained elevation, deliberate whitespace, consistent corner radii.
- Touch targets: minimum 48dp; support large font/display scaling and accessibility semantics.
- Offline is a normal operating mode, not a red error banner.

## Navigation
Five primary destinations: Home, Birds, Breeding, Hatch, More.
More contains Health & Vaccination, Feeding, Inventory, Reports, Settings and Backup & Restore. Keep frequently used actions discoverable without overcrowding bottom navigation.

## Screen acceptance
### Home
- Show farm context, key operational summaries, recent activity and clear quick actions.
- KPI cards must be sourced from repository projections, not locally recomputed inconsistent totals.
- Provide useful first-run empty state and clear path to create first bird/batch.
### Birds
- Search, filters, list rows with ring ID/name, status and meaningful secondary metadata.
- Profile detail uses clear sections for identity, status history, breeding, health and notes.
- Status correction must show audit context and reason.
### Breeding
- Active pairings, history, start/end status and create-pair flow.
- Validation errors appear beside relevant fields and preserve entered values.
### Hatch
- Batch and cycle overview; source lot capacity; assignment and outcome summaries.
- Show remaining capacity before assignment; prevent over-allocation at UI and repository/database layers.
- Aggregate outcome entry must not look like per-egg tracking.
### Health & Vaccination
- Bird-linked timeline, upcoming due items, create event and vaccine record.
### Feeding
- Observation log with explicit wording that feeding entries do not deduct inventory.
### Inventory
- Item balances, movement history, create movement and eligible reversal actions.
- Show source movement and reason for compensating reversal; restricted reversal unavailable if policy is unenforceable.
### Reports
- Read-only cards/charts/tables with definitions and data scope.
### Settings
- Language, date/number display preferences, backup and restore entry points.
### Backup & Restore
- Explain backup contents, timestamp, compatibility and restore impact; stage/validate before replacement.

## Shared component states
Every data screen defines Loading, Empty, Content, Error and Retry states. Forms define Idle, Submitting, ValidationError and Success. Disable duplicate submissions while a write is in progress. Preserve unsaved form values when recoverable.

## Quality gates
- Burmese and English layouts must not clip or overflow.
- No hard-coded user-facing strings.
- TalkBack labels and state descriptions for controls, charts and status chips.
- Contrast and focus order verified.
- UI screenshot/device review required before calling the UI premium or release-ready.
