# GFM Source Recovery Follow-up — 2026-12-01

## Objective
Continue the v2.0.2 source recovery using the already-present Dropbox artifacts, without asking the owner to upload the same files again and without changing application source prematurely.

## Actions performed
- Re-listed `/Gamefowl Farm/GFM2.0.2/` and confirmed the two ZIP files remain present:
  - `GFM_v2.0 (1).zip` — 192,244 bytes
  - `GFM_v2.0 (2).zip` — 88,005 bytes
- Re-listed `/Gamefowl Farm/GFM2.0.2/AI_Studio_Handoff/`.
- Read the SHA256 sidecar, source inventory, final transfer status, verified transfer manifest, schema migration contract, verified test report, and Gradle build log.
- Created temporary Dropbox download URLs for the two ZIPs. The isolated build/container runtime could not resolve Dropbox download hostnames (`Temporary failure in name resolution`), so no ZIP bytes were downloaded, extracted, or hashed in this runtime.
- Read back selected text source files directly from Dropbox.

## New source evidence read back
The incomplete handoff does contain usable text copies of several architectural components:
- `GfmDaos.kt` (23,548 bytes): DAO interfaces for core farm/person/session, birds and status correction, breeding/parentage, hatch, and other feature data.
- `HomeViewModel.kt` (10,172 bytes): Hilt ViewModel combining session, farm, bird, breeding, hatch, health, and inventory repository flows into a `HomeUiState`.
- `AppNavGraph.kt` (5,289 bytes): Navigation Compose graph wiring Home, Birds, Breeding, Hatch, More, Health, Inventory, and Reports routes.
- `001_v2_0_0_to_v2_0_1_triggers.sql` (9,028 bytes): SQL migration trigger definitions covering C-07 correction review, lineage, breeding/parentage, hatch count guards, health subject XOR, and positive feeding quantities.
- The Gradle build log records `BUILD SUCCESSFUL`, production Kotlin + Room KSP compilation, Android test source compilation, and debug APK assembly for the separate repaired v2.0.2 work copy.

This is meaningful additional architectural evidence, but it does not make the text handoff complete. The core Room database, entities, repositories, canonical v2/v3 SQL assets, schema snapshots, and six major feature screens remain listed as missing by the transfer status document. Five transferred files remain explicitly marked inexact and unsafe to use.

## Important archive identity discrepancy
The Dropbox folder contains files named `GFM_v2.0 (1).zip` and `GFM_v2.0 (2).zip`, while `SHA256SUMS.txt` records expected checksums for differently named files:
- `GFM_v2.0.2_Repaired_source.zip`
- `GFM_v2.0.2_build_evidence.zip`
- `GFM_v2.0.2_debug.apk`

The Dropbox download-link response also returned Dropbox content hashes, which are not substitutes for the SHA-256 values in the sidecar. Since the ZIP bytes could not be fetched in this runtime, archive identity remains unverified. Do not assume the two ZIPs are the repaired source/evidence archives solely from their folder location.

## Current conclusion
**Recovery is partially advanced, but complete source recovery is still BLOCKED.**

Verified:
- The Dropbox ZIPs and text handoff exist.
- Several significant Kotlin/SQL source files can be read back from Dropbox.
- The separate repaired v2.0.2 work-copy reports a successful debug build and 14/14 Python SQLite contract probes.

Not verified:
- That either ZIP is the exact repaired source archive named in the SHA256 sidecar.
- The ZIP SHA-256 values.
- The missing Room database/entities/repositories/schema and six feature-screen source files.
- That the current GitHub integration branch builds or is equivalent to the repaired v2.0.2 work copy.
- Android device/runtime migration and UI tests.

## Recommended next steps
1. Use a byte-preserving Dropbox download route that is reachable from a network-enabled environment; download the two existing ZIPs without modifying the Dropbox originals.
2. Compute SHA-256 locally and identify each archive by its actual contents before extraction.
3. If the existing ZIPs are not the repaired source archive, recover that exact archive from the original build workspace or delivery location.
4. Extract to an isolated workspace; inventory and compare all files before any port.
5. Keep the GitHub integration branch unchanged until the complete Room graph and schema history are verified.

## Change safety
- No Dropbox files were changed, moved, deleted, copied, restored, or shared.
- No GitHub application source files were changed.
- No APK was rebuilt in this runtime.
- This document records recovery evidence and limitations only.
