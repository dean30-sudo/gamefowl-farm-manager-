# GFM Source Recovery Follow-up — 2026-12-01

## Objective
Correct the earlier recovery status using Dropbox's connected content-extraction capability. Do not ask the owner to upload the same archives again.

## Verified Dropbox source
- Folder: `/Gamefowl Farm/GFM2.0.2/`
- Source archive: `GFM_v2.0 (1).zip` — 192,244 bytes.
- Evidence archive: `GFM_v2.0 (2).zip` — 88,005 bytes.
- Dropbox `fetch` successfully extracted readable text from both ZIP files. A direct external download of the binary ZIP was not required for source-text inspection.
- The source ZIP extraction exposes 48 package paths.
- The existing GitHub recovery branch `recovery/gfm-v2.0.2-source` already contains 47 staged UTF-8 text files under `recovered-v2.0.2/`.
- Binary `gradle/wrapper/gradle-wrapper.jar` cannot be reconstructed from the text extraction output. It has since been restored on the isolated hardening/integration branches from the official Gradle repository tag `v8.13.0`; Git blob SHA `9bbc975c742b298b441bfb90dbc124400a3751b9` matches upstream exactly, and `gradlew` is executable (`100755`).
- The extracted `AndroidManifest.xml` is lossy because the extraction service strips XML markup. A clearly labelled reconstruction was added to the hardening branch and passed XML parsing, but it is not byte-for-byte verified against the original. The standalone `strings.xml` and `themes.xml` copies were restored separately.
- The Dropbox checksum sidecar records SHA-256 `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d` for a file named `GFM_v2.0.2_Repaired_source.zip`, but the visible Dropbox filename differs. The raw ZIP bytes were not downloaded, so this SHA-256 has not been independently recomputed.

## Direct Dropbox ↔ GitHub content comparison
The following seven critical text files were fetched independently from Dropbox's ZIP content extraction and from the GitHub recovery branch. Their content matched exactly after removing only trailing extraction newlines:
1. `GfmDatabase.kt` — 35,930 characters.
2. `GfmEntities.kt` — 43,275 characters.
3. `GfmRepositories.kt` — 70,486 characters.
4. `HatchScreen.kt` — 49,609 characters.
5. `gfm_schema_v2.sql` — 44,763 characters.
6. Room schema `2.json` — 146,540 characters.
7. `REPAIR_VERIFICATION.md` — 7,807 characters.

This is strong direct evidence that the recovered GitHub text files match the Dropbox source extraction for these critical components. It is not a raw ZIP checksum verification.

## Recovery branch
- Branch: `recovery/gfm-v2.0.2-source`
- Existing head at time of inspection: `25860d05e11af5cfd56b9b576ace51fdd8154814`
- Recovered source root: `recovered-v2.0.2/`
- This remains an isolated source snapshot. It has not been merged into the incomplete integration scaffold or default branch.

## Remaining recovery limitations
- The binary Gradle wrapper JAR still needs byte-preserving recovery or a trusted official replacement.
- The staged Android manifest is lossy and must be restored from a byte-preserving source or verified standalone source.
- The raw archive SHA-256 is not independently verified.
- Historical build/test reports belong to the repaired v2.0.2 work copy; this recovery branch has not been rebuilt in the current runtime.
- Android device runtime, Room migration execution on device, UI/accessibility, Burmese localization completeness, and backup/restore acceptance remain unverified.

## Actions completed
- Listed the Dropbox source and handoff folders.
- Used Dropbox `fetch` directly on both existing ZIPs and inspected the extracted content.
- Confirmed the recovered GitHub branch and inspected its source inventory.
- Compared seven critical Dropbox/GitHub files; all seven matched exactly.
- No Dropbox originals were modified.
- No source was merged into the integration branch or default branch.
- No APK was built and no device test was run in this follow-up.

## Corrected status
**Source text recovery: COMPLETE for the 47 staged UTF-8 files.**
**Wrapper JAR recovery: COMPLETE using the official Gradle 8.13.0 upstream binary.** Original manifest byte-for-byte recovery and raw archive SHA-256 verification remain OUTSTANDING; a valid reconstructed manifest is staged.
**Active-root integration: COMPLETE on isolated branch `integration/gfm-v2.0.2-active-root`.** Clean build validation and device verification are NOT YET COMPLETE.

The previous statement that complete source recovery was blocked because Dropbox ZIP download DNS failed was incorrect: Dropbox's connected text-extraction capability was sufficient to recover and verify the text source content.