# GFM v2 Source Provenance and Dropbox Transfer Review — corrected 2026-12-01

## Objective
Reconcile the current integration scaffold with the owner-provided repaired v2.0.2 source using the connected Dropbox tools. This correction supersedes the earlier conclusion that source recovery was blocked.

## Dropbox locations and artifacts
- Source archive folder: `/Gamefowl Farm/GFM2.0.2/`
- Text handoff folder: `/Gamefowl Farm/GFM2.0.2/AI_Studio_Handoff/`
- `GFM_v2.0 (1).zip` — 192,244 bytes.
- `GFM_v2.0 (2).zip` — 88,005 bytes.
- Dropbox `fetch` successfully extracts readable text content from both ZIP files. A raw binary download is not necessary to inspect and recover the UTF-8 source files.
- Source ZIP text extraction exposes 48 package paths. The dedicated GitHub recovery branch already stages 47 UTF-8 text files under `recovered-v2.0.2/`.
- The binary `gradle/wrapper/gradle-wrapper.jar` cannot be reconstructed from text extraction. It has since been restored from official Gradle repository tag `v8.13.0` on the hardening/active-root branches; its Git blob SHA `9bbc975c742b298b441bfb90dbc124400a3751b9` matches upstream exactly. The Linux `gradlew` mode is `100755`.
- The source ZIP's AndroidManifest.xml is lossy in the extraction output because XML markup is stripped. The hardening/active-root branches contain a clearly labelled reconstructed manifest that passes XML parsing and references the verified application/activity/resources; it is not byte-for-byte verified.
- The sidecar records SHA-256 `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d` for `GFM_v2.0.2_Repaired_source.zip`. The Dropbox display filename differs, and raw ZIP bytes were not obtained, so the raw archive checksum is not independently verified.

## Dropbox ↔ GitHub source comparison
Seven critical files were fetched independently from Dropbox's ZIP extraction and GitHub branch `recovery/gfm-v2.0.2-source`. All seven matched exactly after removing only trailing extraction newlines:
- `GfmDatabase.kt` — 35,930 characters.
- `GfmEntities.kt` — 43,275 characters.
- `GfmRepositories.kt` — 70,486 characters.
- `HatchScreen.kt` — 49,609 characters.
- `gfm_schema_v2.sql` — 44,763 characters.
- Room schema snapshot `2.json` — 146,540 characters.
- `REPAIR_VERIFICATION.md` — 7,807 characters.

The handoff text folder remains incomplete (its transfer status records 32/45 planned source text files and five inexact files). However, the full source ZIP extraction provides the missing source content. The incomplete handoff should not be mistaken for the source archive itself.

## Branches and separation
- Recovered source branch: `recovery/gfm-v2.0.2-source`, head `25860d05e11af5cfd56b9b576ace51fdd8154814`.
- Isolated hardening branch: `implementation/gfm-v2.0.2-hardening`, head `d9648473796e7ebc4f06a1749fd592ffc9e21d4d`.
- The hardening branch is 16 commits ahead of the recovery branch and contains documented feeding UI and C-10 fail-closed patches.
- The incomplete `integration/gfm-v3-database` branch and the default branch have not been merged with the recovered source.

## Historical verification evidence
The repaired v2.0.2 handover reports Gradle 8.13 build/Kotlin+Room KSP compile and debug APK assembly PASS, and an earlier SQLite contract suite 7/7 PASS. Another later handoff report records SQLite contract 14/14 PASS. These are historical evidence snapshots and must not be conflated with a fresh build of the current hardening branch.
- JVM unit tests were NO-SOURCE in the historical report.
- Instrumentation sources compiled, but no assertions ran because the emulator did not finish booting.
- Fresh Room migration/device runtime, UI/accessibility, Burmese localization completeness, and backup/restore acceptance remain unverified.

## Corrected conclusion
**Source text recovery is complete for the 47 staged UTF-8 files.** The earlier statement that source recovery was blocked by Dropbox download DNS was incorrect: Dropbox's connected content-extraction tool was sufficient to retrieve and inspect the text source.

**Outstanding:** raw archive SHA-256 verification; byte-for-byte validation/recovery of the original manifest; fresh build and device testing on `integration/gfm-v2.0.2-active-root`; and remaining architecture/product hardening. The official Gradle wrapper JAR is restored.

## Actions completed
- Re-listed Dropbox source and handoff folders.
- Fetched both ZIPs directly through Dropbox content extraction.
- Verified the existing recovered-source and implementation branches.
- Compared seven critical Dropbox/GitHub files exactly.
- Read the hardening patch report and inspected the current fail-closed C-10 guards and feeding UI copy.
- No Dropbox originals were modified.
- No default-branch merge or deployment was performed.
