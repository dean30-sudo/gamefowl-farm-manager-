# Source file change log

Original files changed: 20
Original files removed from active project: 3
Files added: 6

## Changed original files
- `PROJECT_HANDOVER.md`
- `README.md`
- `app/build.gradle.kts`
- `app/src/main/kotlin/com/dean/gamefowlmanager/MainActivity.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmDaos.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmDatabase.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/local/GfmEntities.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/data/repository/GfmRepositories.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/domain/policy/GfmPolicies.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/birds/BirdsScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/breeding/BreedingScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/hatch/HatchScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/health/HealthScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/home/HomeScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/home/HomeViewModel.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/inventory/InventoryScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/more/MoreScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/reports/ReportsScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/ui/navigation/AppDestination.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/ui/navigation/AppNavGraph.kt`

## Removed original files
- `app/src/main/assets/gfm_schema_v1.sql`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/assets/AssetsScreen.kt`
- `app/src/main/kotlin/com/dean/gamefowlmanager/feature/finance/FinanceScreen.kt`

## Added files
- `REPAIR_VERIFICATION.md`
- `SOURCE_INVENTORY.md`
- `app/src/main/assets/gfm_schema_v2.sql`
- `verification/fixtures/gfm_schema_v1.sql`
- `verification/sqlite_contract_test.py`
- `SOURCE_CHANGELOG.md` (this file)


## Build-verification handoff additions

The subsequent build-verification handoff added the official Gradle 8.13 wrapper scripts/JAR and `distributionSha256Sum`; a configurable Linux provisioning script and build instructions under `tools/`; and `app/src/androidTest/java/com/dean/gamefowlmanager/data/local/GfmDatabaseMigrationInstrumentedTest.kt`. The latter compiles but could not execute because the TCG emulator did not finish booting. The Hatch UI/ViewModel wiring now exposes the existing aggregate assignment/outcome APIs while keeping legacy cohorts separate. `REPAIR_VERIFICATION.md` records the final test outcomes and known gaps. See the adjacent delivery evidence bundle for logs and checksums.

