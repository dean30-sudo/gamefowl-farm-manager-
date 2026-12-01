# Source inventory and change log

## Project contents

- `app/src/main/kotlin/com/dean/gamefowlmanager/`: Android application source (Compose UI, Room entities/DAOs/database, repositories, domain policy, navigation, Hilt).
- `app/src/main/res/`: existing Android resources; localization is incomplete and significant UI text remains hardcoded.
- `app/src/main/assets/gfm_schema_v2.sql`: v2 SQLite contract; the historical source DDL is retained as `verification/fixtures/gfm_schema_v1.sql`.
- `migrations/`: historical migration material retained from the supplied project.
- `verification/`: SQLite-only tests and historical v1 schema fixture.
- Root Gradle Kotlin DSL, manifest, proguard config, README and handover retained/updated.

## File-by-file changes (grouped by source files)

- `app/build.gradle.kts`: app version set to 2.0.2/versionCode 4 (source already configured for Room schema exports and tests).
- `data/local/GfmEntities.kt`: removes EggRecord entity and trailing asset entities; adds aggregate incubation assignment and hatch outcome entities.
- `data/local/GfmDaos.kt`: removes per-egg CRUD declarations; adds aggregate assignment/outcome DAO operations.
- `data/local/GfmDatabase.kt`: Room schema version 2, v1→v2 registered migration, refusal guards for non-aggregatable egg rows and excluded movement types, excluded asset/finance table removal, install guards on open.
- `data/repository/GfmRepositories.kt`: feeding recording no longer deducts stock; adds transactional assignment/outcome entry points; removes asset/finance repositories.
- `domain/policy/GfmPolicies.kt`: removes transfer/feeding movement enums and asset/finance report references.
- `feature/home/HomeViewModel.kt`, `feature/home/HomeScreen.kt`: removes asset dashboard fields/actions and farm fallback behavior.
- `feature/more/MoreScreen.kt`, `ui/navigation/AppNavGraph.kt`, `ui/navigation/AppDestination.kt`: bounded settings/navigation; asset and finance routes removed; one-farm selection behavior.
- `feature/inventory/InventoryScreen.kt`: calls observation-only feeding method; removes transfer movement choices.
- `feature/reports/ReportsScreen.kt`: removes asset/finance report fields.
- `app/src/main/assets/gfm_schema_v1.sql`: removed from active app assets; historical input retained under `verification/fixtures/`.
- `app/src/main/assets/gfm_schema_v2.sql`: updated active schema contract; excludes forbidden tables and adds aggregate tables/guards.
- `README.md`, `PROJECT_HANDOVER.md`: reflect actual work and incomplete status; `REPAIR_VERIFICATION.md`, `SOURCE_INVENTORY.md`: evidence and limitations.
- `verification/sqlite_contract_test.py`: local SQLite-only contract tests.

The change listing is a direct source-file inventory, not a claim that every user acceptance clause has been implemented. Details and gaps are in the verification report.

See `SOURCE_CHANGELOG.md` for the complete original-to-repaired file list.


## Build-verification handoff supplement

The final handoff adds `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, and the pinned Gradle 8.13 checksum in `gradle-wrapper.properties`; the official-source toolchain provisioner and portable build instructions in `tools/`; and Android instrumentation test sources for fresh Room creation and transactional `MIGRATION_1_2` cases. `REPAIR_VERIFICATION.md` contains the final evidence and limitations. The instrumentation tests compiled but did not execute because the software emulator remained in boot state and rejected installation. This supplement updates the historic inventory above; final archive membership is listed in the delivery evidence bundle.

