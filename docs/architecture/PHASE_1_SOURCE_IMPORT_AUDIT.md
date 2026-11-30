# GFM V1 Foundation — Source Import Audit

**Audit date:** 2026-11-30  
**Target branch:** `architecture/project-scaffold-v1`  
**Purpose:** Establish whether the repaired GFM v2.0.2 handoff is complete enough to import as the V1 Android foundation.

## Finding

The GitHub repository currently contains the README on `main` and the proposed folder scaffold plus architecture document on `architecture/project-scaffold-v1`. The Android source has not yet been imported.

A Dropbox handoff exists at `/Gamefowl Farm/GFM2.0.2/AI_Studio_Handoff/`. Its transfer report and verified manifest explicitly identify incomplete and inexact source files. Therefore, the handoff text files must not be treated as a complete, byte-exact source archive.

## Verified project/toolchain facts from the handoff

- OpenJDK 21.0.13.1
- Gradle 8.13 wrapper distribution
- Android Gradle Plugin 8.13.0
- Kotlin / Compose plugins 2.2.20
- KSP 2.2.20-2.0.4
- Hilt 2.57.2
- Room 2.7.1
- Android SDK Platform 36; Build Tools 36.0.0
- The handoff records a successful debug build and Android-test APK assembly.
- The handoff records SQLite contract probes passing 14/14.
- JVM unit tests were NO-SOURCE; Android instrumentation sources compiled but did not execute because no device/emulator was attached.
- Runtime UI, Room/device migrations, accessibility, Burmese localization, backup/restore and physical-evidence validation remain unverified.
- The APK described in the handoff is debug-signed, not a production release.

## Source transfer blockers

The Dropbox transfer status identifies 13 absent source files:

1. `app/schemas/.../2.json`
2. `app/schemas/.../3.json`
3. `app/src/main/assets/gfm_schema_v2.sql`
4. `app/src/main/assets/gfm_schema_v3.sql`
5. `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmDatabase.kt`
6. `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmEntities.kt`
7. `app/src/main/kotlin/com/dean/gamefowlmanager/data/GfmRepositories.kt`
8. `app/src/main/kotlin/com/dean/gamefowlmanager/feature/birds/BirdsScreen.kt`
9. `app/src/main/kotlin/com/dean/gamefowlmanager/feature/breeding/BreedingScreen.kt`
10. `app/src/main/kotlin/com/dean/gamefowlmanager/feature/hatch/HatchScreen.kt`
11. `app/src/main/kotlin/com/dean/gamefowlmanager/feature/health/HealthScreen.kt`
12. `app/src/main/kotlin/com/dean/gamefowlmanager/feature/home/HomeScreen.kt`
13. `app/src/main/kotlin/com/dean/gamefowlmanager/feature/inventory/InventoryScreen.kt`

Five transferred source files are explicitly marked `INEXACT_DO_NOT_USE`:

- `domain/policy/GfmPolicies.kt`
- `feature/more/MoreScreen.kt`
- `ui/components/GfmComponents.kt`
- `gradlew`
- `gradlew.bat`

The handoff states that the original repaired project and complete local handoff retained these files, but the Dropbox text transfer did not preserve all of them. A source ZIP is present in the Dropbox project folder; it has not been extracted or independently verified in this repository.

## Import gate

Do not create a new Gradle project by guessing or silently replace missing files. Do not import the five inexact text files. Before Foundation implementation:

1. Obtain and extract the complete repaired source archive.
2. Compare extracted files against the verified source manifest/checksums where available.
3. Restore all 13 absent files and the five inexact files from the complete source, not from the damaged text handoff.
4. Verify Gradle wrapper JAR and wrapper scripts, Gradle settings, plugin versions, Room schemas, SQL assets and migration sources.
5. Review the imported source against the approved V1 scope (Finance excluded) and documented C-07/C-10 constraints.
6. Run the documented build and tests in a reproducible environment; report device-only tests as NOT RUN if no device is available.

## Current status

**Foundation implementation: BLOCKED on complete, verified source import.**  
The folder scaffold is present. No Android implementation or new build is claimed by this audit.
