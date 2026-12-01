# Final verification report — Gamefowl Farm Manager v2.0.2

## Overall status

**Debug build produced; not release-ready.** This is the existing supplied Android source, repaired only where the evidence and V1 requirements justified changes. The debug APK assembled and its package metadata/signature were independently inspected. The SQLite contract suite passed. The source code and Android instrumentation tests compile. However, the connected tests could not install the app because the software emulator never finished booting, so the app was not launched and **no Android instrumentation assertions ran**. No claim is made that Room fresh-install creation or the Room migration passed on a device.

## Source provenance and changes

The exact Dropbox input `/Gamefowl Farm/GFM_v2.0.zip` was downloaded and preserved at `/home/ubuntu/GamefowlFarmBuild/Original/GFM_v2.0.zip`; an untouched duplicate is `/home/ubuntu/GamefowlFarmBuild/GFM_v2.0_untouched.zip`. Both have SHA-256:

`1141d1ec40ae00a7523179a80aa8e859728cb4d78b4d2f545edc05abd948f58e`

The initial archive-to-working-tree inventory matched 41 files with no missing/extra files before the build-wrapper and evidence additions. The final source ZIP is created separately from this build directory; its checksum is listed in the adjacent delivery `SHA256SUMS.txt` file. The Gradle wrapper scripts/JAR were absent from the supplied snapshot and are now included, with `distributionSha256Sum` pinning the official Gradle 8.13 distribution. The source ZIP excludes generated Gradle/Android build outputs, SDK caches, and machine-specific `local.properties`.

The aggregate assignment and outcome transactions are exposed through the Hatch UI/ViewModel. Legacy cohort workflows remain separate; no per-egg CRUD was added. The app manifest has no `INTERNET` permission. Finance/assets/structure/map/maintenance/cloud/account/subscription/billing functionality remains outside V1 scope, and feeding remains observation-only without stock deduction. These scope observations are not a substitute for a complete product-acceptance audit.

## Toolchain and versions

| Component | Verified version/configuration |
|---|---|
| Java | OpenJDK 21.0.13.1 |
| Gradle | 8.13; official distribution SHA-256 `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78` |
| Android Gradle Plugin | 8.13.0 |
| Kotlin / Compose plugins | 2.2.20 |
| KSP | 2.2.20-2.0.4 |
| Hilt | 2.57.2 |
| Room | 2.7.1 |
| Android SDK | compile/target 36; min 26 |
| Android Build Tools | 36.0.0 |
| Platform Tools | 37.0.3 |
| Emulator | API 36, TCG/software emulation; `/dev/kvm` unavailable |

The toolchain logs include an SDK XML compatibility warning (installed metadata v4; current command-line tools report support only through v3) and the Android SDK Manager deprecation notice. The build also packaged `libandroidx.graphics.path.so` without stripping. Review the pinned Gradle 8.13 security advisories and these toolchain warnings before any production release; the pin was preserved rather than altered without compatibility evidence.

## Verification sequence and results

1. **Source inventory — PASS.** The original archive hash and initial archive-to-working-tree inventory were recorded. Final ZIP inventory and checksums accompany the delivery.
2. **Gradle configuration — PASS.** `./gradlew help` completed successfully using the added wrapper; see `gradle_configuration.log`.
3. **JVM unit tests — task PASS, tests `NO-SOURCE`.** `./gradlew testDebugUnitTest` completed successfully, but Gradle reported `kspDebugUnitTest`, `compileDebugUnitTestKotlin`, and `testDebugUnitTest` as `NO-SOURCE`. **Zero JVM unit tests executed.**
4. **SQLite contracts — PASS, 7/7.** `python3 verification/sqlite_contract_test.py` passed seven tests covering fresh schema/scope, aggregate assignment/outcome exact capacity, C-07 reserved successor/self-review/owner-only DECEASED review/immutability, C-10 exact/over reversal cap/approver role/distinct-person boundary, and non-destructive migration preflight guards for legacy egg and feeding/transfer data. These tests use Python's SQLite engine; they are **not Room migration executions**.
5. **Room/KSP Kotlin compile — PASS.** `./gradlew compileDebugKotlin` completed successfully.
6. **Android instrumentation source compile — PASS.** `./gradlew compileDebugAndroidTestKotlin` completed successfully. The added instrumented tests call the actual `DatabaseModule.MIGRATION_1_2` method and check fresh Room database creation, clean migration, and fail-closed/transaction-preserved egg and feeding/transfer legacy data. Compilation alone does not validate runtime behavior.
7. **Debug APK assembly — PASS.** `./gradlew assembleDebug` completed successfully.
8. **APK inspection — PASS.** Independent APK Analyzer/aapt/signature inspection is recorded in `apk_inspection_apkanalyzer.txt`.
9. **Install/run and connected instrumentation — NOT COMPLETED.** The API 36 emulator was started with TCG because `/dev/kvm` is absent. It appeared as `device` to ADB and package listing worked, but `sys.boot_completed` remained blank. `connectedDebugAndroidTest` failed while installing the APK (`Broken pipe` from the Android package service); the report states “Starting 0 tests”. A separate `adb install` attempt returned the explicit error `Error: device is still booting`. No app launch or Android test assertion ran.
10. **Fresh-install database / Room v1→v2 migration and rollback — NOT EXECUTED.** The instrumentation sources compiled, but no emulator/device test ran. The seven SQLite contract/preflight checks must not be represented as equivalent evidence.

## Debug APK details

- Delivery file: `GFM_v2.0.2_debug.apk` (see adjacent `SHA256SUMS.txt` for the digest).
- Built from: `app/build/outputs/apk/debug/app-debug.apk`.
- Package: `com.dean.gamefowlmanager.debug`.
- Version: `versionCode 4`, `versionName 2.0.2-debug`.
- minSdk 26; targetSdk 36; compileSdk 36.
- Size: **19,141,018 bytes**.
- SHA-256: `2faa4fdcebfc9d0f370f8d4abd108f27d394578ff3643d73dba4212f2eec236d`.
- Debuggable and signed with Android Debug certificate (v2). No release signing credentials or private keys were requested or exposed. No INTERNET permission is present.

## Remaining gaps and risks

- Fresh Room DB creation and the actual v1→v2 migration, including rollback/fail-closed legacy cases, still need execution on a fully booted emulator or device. The current emulator blocker is software TCG startup (`/dev/kvm` unavailable; Android package installer says device is still booting).
- There are no JVM unit-test sources. The connected Android task started zero tests.
- The full V1 acceptance matrix is not certified. Burmese localization and language selection, encrypted backup/restore workflow, accessibility/loading/empty/error checks, full multi-farm integrity, and some C-07/C-10 evidence workflows remain incomplete. Hatch selection/source/evidence/idempotent bird registration behavior is not established by the current tests. The legacy cohort workflow is distinct from the newly wired aggregate workflow.
- No screenshots or visual UI/device validation were produced.
- A successful debug build is not a release-security approval. Review the Gradle/toolchain warnings and verify production signing yourself.

## Delivery and external actions

The final repaired source ZIP, debug APK, build evidence bundle, and checksum sidecar are prepared locally under `/home/ubuntu/GamefowlFarmBuild/delivery/`. The available Dropbox connector supports inline UTF-8 text creation but has no byte-preserving binary upload operation; no source ZIP, APK, or evidence ZIP could be uploaded to `/Gamefowl Farm/`. No Dropbox file request or shared link was created. No Notion records were modified, and nothing was deployed or published.

