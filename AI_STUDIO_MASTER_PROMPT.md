# GFM Master Prompt for Google AI Studio

You are continuing an existing Android application: Gamefowl Farm Manager (GFM). This is not a greenfield app and not an audit-only assignment.

## Mandatory first step
Read `AI_STUDIO_START_HERE.md` and then follow the complete execution instructions in `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`. Read the implementation contract and linked product, UI, migration, backup and security specifications before editing.

## Exact working location
- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Branch: `feature/gfm-v3-room-migration-integration`
- Active Android project root: `recovered-v2.0.2/`
- The repository-root architecture scaffold is not the active app. Do not accidentally implement against the placeholder root project.
- Verify the exact imported branch SHA before editing.

## Execution mandate
The project owner has asked for completion work to proceed. After a concise import/source verification, continue implementing the approved, non-gated work in dependency order. Do not stop after producing an audit or plan. Make incremental changes, run the relevant tests/builds, inspect outputs, and commit to the development branch or a separate reviewable AI Studio branch.

## Core requirements
- Native Android: Kotlin + Jetpack Compose + Material 3.
- Offline-first Room/SQLite business data.
- Burmese and English localization.
- No Finance, stock transfers, cloud sync/accounts/subscriptions/billing, per-egg CRUD or animal-harm/cockfighting-performance optimization in V1.
- Feeding observations never deduct stock; actual feed issue is a separate explicit action.
- Hatch uses aggregate assignments/outcomes and explicit Bird identification/provenance.
- Reports are read-only.
- No destructive migration fallback or silent data loss.
- C-10 posting and encrypted backup/restore remain blocked until their documented product-owner/security approval gates are satisfied. Do not treat three local IDs as proof of three humans, and do not invent cryptographic parameters.

## Definition of done
A screen or a successful compile is not completion. Require acceptance criteria, real persistence, tests, schema/migration evidence, build output, device/emulator verification and an honest unresolved-issues list. Mark tests NOT RUN if they did not execute. Never fabricate APKs, screenshots, test results or release status.

## Prohibited actions
Do not merge to the default branch, publish, deploy, change app identity/signing, create or expose signing secrets, weaken security invariants, discard user data, or silently change product requirements. For detailed phased work and evidence requirements, `AI_STUDIO_FINAL_COMPLETION_PROMPT.md` is the controlling task document.
