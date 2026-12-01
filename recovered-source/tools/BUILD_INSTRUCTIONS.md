# Reproducible Android build handoff

This is the repaired v2.0.2 project with a Gradle 8.13 wrapper (including wrapper JAR/scripts) and an official-source Android toolchain provisioner. It targets JDK 17 or newer; this verification used OpenJDK 21.0.13.1, Android SDK Platform 36, and Build Tools 36.0.0. `gradle-wrapper.properties` pins the official Gradle 8.13 distribution SHA-256.

## Provision (Linux)

From the project root:

```bash
ROOT="$PWD/.gfm-build-env" ./tools/provision_android_build_env.sh
source "$PWD/.gfm-build-env/tools/environment.sh"
```

The script obtains Gradle from `services.gradle.org` and Android command-line tools from `dl.google.com`, checks the official Gradle checksum and the published command-line-tools checksum, accepts the required Android SDK licenses, and installs `platforms;android-36`, `build-tools;36.0.0`, and `platform-tools`. Keep `.gfm-build-env/` outside a source-control commit or source archive; it contains SDK/tool downloads. A different external root can be supplied with `ROOT=/absolute/path`.

## Build and verification commands

Run from the project root after provisioning:

```bash
./gradlew --version
./gradlew help
./gradlew testDebugUnitTest
python3 verification/sqlite_contract_test.py
./gradlew compileDebugKotlin
./gradlew compileDebugAndroidTestKotlin
./gradlew assembleDebug
```

With a fully booted Android emulator/device attached, additionally run:

```bash
./gradlew connectedDebugAndroidTest
```

The SQLite Python suite validates SQLite DDL, trigger, capacity, C-07/C-10, and legacy preflight contracts. It is not a Room migration test. This source also includes Android instrumentation tests for fresh Room database creation and the actual `DatabaseModule.MIGRATION_1_2` method, with transactional fail-closed egg and feeding/transfer cases. Those test sources compiled in the handoff verification, but **did not execute here**: the TCG emulator never completed boot, and `adb install` returned `Error: device is still booting`. Likewise, `testDebugUnitTest` succeeds with `NO-SOURCE`; there are no JVM unit-test sources in this project.

See `REPAIR_VERIFICATION.md` for the precise evidence, APK metadata, limitations, and device failure record. The delivered APK is debug-signed and is not a production/release artifact.

