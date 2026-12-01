# Session and farm-context repair

**Base:** Dropbox `/Gamefowl Farm/GFM2.0.2/GFM_v2.0 (1).zip` task-folder snapshot (192,244 bytes; recorded SHA-256 `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`).
**Branch:** `recovery/gfm-v2.0.2-session-context-fix-v2`
**Status:** source edits committed to an isolated recovery branch; not built or runtime-tested.

## Changes applied

1. `MainActivity.kt`: when the persisted operator is no longer active, choose an active owner, then another active staff member. Never fall back to an inactive staff record. The shell's displayed active person follows the same active-only rule.
2. `HomeViewModel.kt`: active-person resolution now uses only active staff. Farm selection no longer falls back to an arbitrary inactive staff member; if no active operator exists, it does not create a new session for that farm.
3. `ReportsScreen.kt`: if the persisted session farm cannot be found, the report flow resolves to no farm rather than silently selecting the first farm in the database.

## Safety intent

These changes prevent stale/inactive operators from being silently selected as the active actor and prevent Reports from displaying another farm's data when the session farm is missing. They do not replace DAO/trigger authorization; all mutation paths still require independent active-actor enforcement.

## Verification performed

- Recovered the exact text of the three files from the task-folder ZIP text extraction.
- Compared the archived `HomeViewModel.kt` text with its separately read-back Dropbox handoff copy; the contents matched.
- Applied targeted one-occurrence replacements to each source file through GitHub contents API and received commit SHAs.
- Static readback after edits is still required; no Kotlin/Gradle build, unit test, Room test, or device test ran in this environment.

## Required verification before merge

- Confirm all active write paths enforce active actor and farm membership at repository and database layers.
- Add tests for active persisted operator, inactive persisted operator, active owner fallback, active non-owner fallback, and no active staff.
- Add Reports farm-isolation tests for deleted/missing session farm and farm switching.
- Run Gradle 8.13 build and Android Room/device tests on the exact repaired source.
- Reconcile this snapshot with the later Room v3 repaired source before applying/merging these edits there.

## Important limitation

This is an isolated repair of the task-folder (1) snapshot. It is not claimed to be the later final Room v3 worktree, and must not be merged into `main` as the final app. The archive extraction is text-based rather than byte-preserving; the AndroidManifest and Gradle wrapper JAR were not recovered.