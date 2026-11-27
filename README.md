# Gamefowl Farm Manager

Private Android application project.

## Import status

This repository is reserved for the verified Gamefowl Farm Manager Android source.
The application source has **not yet been imported**. Do not import this repository into
Google AI Studio Build until the Kotlin/Gradle project files are present and verified.

## Product scope — V1

- Android, offline-first local data
- Home dashboard
- Birds
- Breeding & Pairing
- Egg & Hatch (aggregate assignment and hatch outcomes; no per-egg CRUD)
- Health & Vaccination
- Feeding observations only (no automatic stock deduction)
- Inventory & Stock
- Read-only Reports

Finance is excluded from V1 and reserved for a later update. Cloud sync, accounts,
subscriptions, billing, farm assets/structures, maps, maintenance, and per-egg CRUD
are out of scope.

## Engineering and design requirements

- Preserve existing data architecture, validations, and workflows unless a verified
  defect requires a documented correction.
- Premium editorial field-journal + agricultural operations dashboard visual direction.
- Palette: forest green #173B32, deep green #10231F, ivory #F6F4EE, sage, restrained
  brass #C6A66B, slate, and accessible status colors.
- Use accessible contrast, scalable typography, consistent spacing, and touch targets.
- No secrets, signing keys, passwords, or credentials in this repository.

## Source-of-truth and release gates

1. Import the latest verified premium-redesign source, not an unverified intermediate.
2. Confirm Gradle wrapper, Android Gradle Plugin, Kotlin, JDK, and Android SDK compatibility.
3. Run build, unit, Room/database, migration, and available device/instrumentation tests.
4. Mark tests that did not execute as BLOCKED or NOT RUN, never PASS.
5. Verify install, persistence, backup/restore, and Burmese localization before release.
6. Do not publish or sign a production release without the owner's explicit approval.

## Current status

- Repository created and private.
- Source import: pending.
- Premium UI implementation and validation: pending verification.
- Google AI Studio Build import: not yet performed.
