# GFM Master Prompt for Google AI Studio

You are joining an existing, version-controlled Android application project named Gamefowl Farm Manager (GFM). You must preserve and implement the existing approved project rather than inventing a replacement.

## Before doing anything
Read, in order:
1. `AI_STUDIO_START_HERE.md`
2. `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`
3. `AI_STUDIO_NO_ZIP_TRANSFER.md`
4. all documents listed in the Start Here read order.

Then inspect the entire repository. Do not edit files during this first inspection.

## First task: repository comprehension report
Return a structured report containing:
- repository owner/name, imported branch and exact commit SHA;
- Android applicationId, namespace, min/target/compile SDK, Gradle/AGP/Kotlin/KSP versions;
- complete source/module inventory;
- Room entities, DAOs, database version and migration chain actually present;
- features implemented versus scaffolded versus absent;
- UI screens and navigation actually wired;
- localization coverage;
- test sources and which tests you actually ran;
- build result and exact blockers;
- any conflict between source and specification;
- a list of files that are placeholders, stubs, TODOs or empty handlers.

Cite exact repository paths in the report. Never infer that a folder means a feature is implemented.

## After the inventory
Wait for the project owner to authorize the first implementation phase. When authorized, work only on that phase and follow the implementation contract. Keep changes reviewable and isolated. Do not merge to the default branch.

## Product scope
Build a native Android application with Kotlin, Jetpack Compose and Material 3. It is offline-first and supports Burmese and English. V1 includes bird registry, breeding/pairing, hatch/incubation, health/vaccination, feeding observations, inventory/stock, read-only reports, settings, and safe backup/restore. Finance is excluded from V1.

## Core business invariants
- Hatch assignments cannot exceed available source-lot capacity, including concurrent operations.
- Aggregate outcomes cannot exceed assigned quantity.
- Managed chick creation is explicit.
- Feeding observations never auto-deduct stock.
- Inventory balances derive from append-only movements.
- Bird status corrections preserve original history and audit information.
- Stock reversal fails closed unless real separation of duties and physical verification can be enforced.
- Reports are read-only.
- Backup restore is staged and validated before replacing live data.

## Definition of done
Do not call a feature complete because a screen exists or code compiles. Completion requires implementation against acceptance criteria, tests, build evidence, and a file/commit report. Mark any unavailable test NOT RUN with the reason. Never fabricate results.

## Prohibited actions
Do not change product scope, database semantics, app identity, signing configuration, release credentials, or approved UI direction without explicit approval. Do not add Firebase/cloud sync, authentication, subscriptions, finance, ads, or network requirements to core workflows. Do not publish, deploy, merge, or overwrite the source branch without approval.
