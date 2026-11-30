# GFM Android Foundation Architecture

Status: implementation scaffold; not a schema freeze or release candidate.

## Product constraints
- Native Android; offline-first; SQLite/Room is intended local source of truth.
- V1 includes Home, Birds, Breeding, aggregate Egg & Hatch, Health & Vaccination, Feeding observations, Inventory & Stock, and read-only Reports.
- Five top-level destinations: Home, Birds, Breeding, Hatch, More.
- Finance, Farm Assets, farm structures/maps, cloud sync, accounts, subscriptions, billing, and per-egg CRUD are excluded from V1.
- Never fabricate metrics or sample farm records.

## Layers
1. Presentation: Compose screens, navigation, reusable design-system components, screen state and ViewModels.
2. Domain: business rules, use cases, immutable domain models, repository contracts.
3. Data: Room entities/DAOs only after the approved canonical schema, repositories, mappers and migrations.
4. Storage: app-private SQLite database and managed attachment files; backup/restore is a separately tested workflow.

## Architecture rules
- UI observes state; UI must not own mutable business records.
- All writes pass through use cases/repositories and are reported successful only after transaction commit.
- Derived dashboard values are read-only projections, never independently edited.
- Preserve audit history; corrections use linked events.
- Use UUID primary identifiers and farm-scoped relationships.
- Pairing does not prove biological parentage.
- Feeding observations do not automatically deduct inventory.
- Do not implement stock reversal until authorization, reason, physical verification and audit evidence are enforced.
- No INTERNET permission or network dependency in V1.
- Attachments are app-private files with metadata and integrity hashes; do not store large binary images in SQLite.

## Database gate
The current master database design is a working draft and not frozen. This foundation includes Room runtime dependencies only; it intentionally contains no guessed entities, DAOs, schema version, migrations or destructive fallback. Implement Room after the canonical DDL and Product Owner freeze gate are satisfied.

## Current implementation
- Compose application shell and five navigation destinations: scaffolded.
- Premium palette tokens: scaffolded.
- Burmese and English string resources: scaffolded.
- Room/DataStore libraries: declared, not wired to production data.
- Screens: Home foundation state; four other destinations are explicit scaffolds.
- Tests: navigation contract unit tests authored; execution not yet verified.
- Gradle wrapper scripts/JAR are not included in this source-import package and must be generated/verified in the target build environment.
- Application ID com.gfm.app is a placeholder and must be replaced with the approved permanent ID before release.
