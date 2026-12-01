# Session and farm-context repair

**Base:** Dropbox `/Gamefowl Farm/GFM2.0.2/GFM_v2.0 (1).zip` task-folder snapshot (192,244 bytes; recorded SHA-256 `2a75758502bdef8657b723c6feb4c1c578dda8bcf7f830b56f143d5a11e68b6d`).
**Branch:** `recovery/gfm-v2.0.2-session-context-fix-v2`
**Status:** source edits committed to an isolated recovery branch; not built or runtime-tested.

## Changes applied

1. `MainActivity.kt`: persisted operator recovery and shell display now choose only active staff.
2. `HomeViewModel.kt`: active-person resolution uses only active staff. Farm selection no longer falls back to an arbitrary inactive staff member; if no active operator exists, it does not create a new session for that farm.
3. `BirdsScreen.kt`, `BreedingScreen.kt`, `HatchScreen.kt`, `HealthScreen.kt`, and `InventoryScreen.kt`: each feature's session/operator resolution now falls back only to active staff; inactive staff cannot become the active actor through a stale session.
4. `MoreScreen.kt`: when the persisted operator is inactive, choose an active owner or another active staff member; operator choices remain filtered to active staff.
5. `ReportsScreen.kt`: if the persisted session farm cannot be found, the report flow resolves to no farm rather than silently selecting the first farm in the database.

## Safety intent

These changes prevent stale/inactive operators from being silently selected as the active actor across the main shell and all feature session resolvers, and prevent Reports from displaying another farm's data when the session farm is missing. They do not replace DAO/trigger authorization; all mutation paths still require independent active-actor enforcement.

## Verification performed

- Recovered the Kotlin source text from the task-folder ZIP text extraction.
- Compared the archived `HomeViewModel.kt` text with its separately read-back Dropbox handoff copy; the contents matched.
- Scanned the Kotlin source snapshot for `staff.firstOrNull()` and `farms.firstOrNull()` session fallbacks; found inactive-staff fallbacks in MainActivity, Birds, Breeding, Hatch, Health, Home, and Inventory, plus a cross-farm fallback in Reports.
- Applied targeted replacements to nine Kotlin files through GitHub contents API.
- Re-read all eight edited files; static scan confirms no remaining bare `staff.firstOrNull()` fallback and no Reports `farms.firstOrNull()` session fallback.
- Added `verification/session_context_static_test.py` as a repeatable source-regression guard for these nine files. It has not been executed.
- Added `.github/workflows/gfm-recovery-build.yml` to run the static/SQLite checks and a Gradle 8.13 Android build on GitHub Actions. No workflow run is currently visible through the connected GitHub run query, so no CI result is claimed.
- No Kotlin/Gradle build, unit test, Room test, or device test ran in this environment.

## Required verification before merge

- Confirm all active write paths enforce active actor and farm membership at repository and database layers.
- Add tests for active persisted operator, inactive persisted operator, active owner fallback, active non-owner fallback, and no active staff.
- Add Reports farm-isolation tests for deleted/missing session farm and farm switching.
- Run Gradle 8.13 build and Android Room/device tests on the exact repaired source.
- Reconcile this snapshot with the later Room v3 repaired source before applying/merging these edits there.

## Important limitation

This is an isolated repair of the task-folder (1) snapshot. It is not claimed to be the later final Room v3 worktree, and must not be merged into `main` as the final app. The original AndroidManifest was not byte-recovered; a clearly marked minimal manifest was reconstructed from the compiled APK manifest tree and added only on this repair branch. An unverified framework icon reference was subsequently removed to avoid an unresolved Android resource reference. The Gradle wrapper JAR remains unavailable. The reconstructed manifest is not source-identical and must be validated by a build.