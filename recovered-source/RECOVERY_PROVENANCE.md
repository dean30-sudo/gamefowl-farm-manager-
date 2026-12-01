# Recovered GFM v2.0.2 archive snapshot — provenance and limits

**Recovery date:** 2026-12-01  
**Dropbox input:** `/Gamefowl Farm/GFM2.0.2/GFM_v2.0 (1).zip`  
**Recorded input SHA-256:** `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`  
**Recorded input size:** 192,244 bytes  
**Git branch:** `recovery/gfm-v2.0.2-archive-snapshot`  
**Snapshot location:** `recovered-source/`

## What was recovered

The Dropbox archive text-extraction service exposed 48 archive entries as readable text. Forty-six project text files were restored under `recovered-source/`; the two excluded entries are listed below. The two XML resource files (`strings.xml` and `themes.xml`) were restored from their individual Dropbox text handoff copies because ZIP extraction removed XML markup.

## Excluded / not byte-recovered

- `app/src/main/AndroidManifest.xml`: Dropbox's text extraction stripped XML tags, so the original source file was not recovered. The session-context-fix branch adds a clearly marked minimal reconstruction from the compiled APK manifest tree; it is not byte-identical and has not been build-verified.
- `gradle/wrapper/gradle-wrapper.jar`: binary JAR; the text extractor returned rendered/garbled content, not the original bytes. It was deliberately not committed.

## Provenance warning

This is the **task-folder (1) snapshot**, not the historical `/Gamefowl Farm/GFM_v2.0.zip` build input and not a verified copy of the later local repaired worktree. The repair report says the two ZIPs differ in 11 shared files and the task-folder snapshot contains 7 additional files. The archive README describes Room v2 and says aggregate Hatch APIs are not yet wired into the Hatch screen. Later repair reports describe Room v3 and other fixes. Therefore this branch is a recoverable baseline/source snapshot for inspection and comparison only; do not label it as the final repaired source or merge it into `main` without exact-source reconciliation.

## Integrity limitations

The ZIP extraction service returns text, not byte-preserving archive members. A terminal newline may be added by the extraction layer. Although the restored HomeViewModel text was compared against the separately read-back handoff copy and matched, the complete set has not been re-hashed against the original ZIP members. Treat the branch as a text-recovered snapshot, not a cryptographically verified archive reconstruction.

## Build status

This branch has not been built. It is not standalone-build complete because the Android manifest and Gradle wrapper JAR are absent. No APK was generated from this recovered branch. No production source, Dropbox original, or `main` branch was overwritten.
