# Gamefowl Farm Manager v2.0.2 (repaired work copy)

This continues the owner-supplied repaired Android project; it is not a greenfield replacement. The exact input ZIP was preserved byte-for-byte outside this source tree. The app remains Kotlin, Jetpack Compose, Room, Hilt/KSP, and offline-first. V1 scope exclusions remain: no Finance, farm assets/structures/maps/maintenance, cloud sync/accounts/subscriptions/billing, or per-egg CRUD. Feeding is intended as observation only, without stock deduction. The aggregate incubation assignment and hatch outcome APIs are now wired to the Hatch UI; the legacy cohort workflow remains separately labeled.

## Current verification status

A reproducible Gradle 8.13 wrapper and an official-source Android SDK provisioning script are included. `assembleDebug` completed successfully, the Room/KSP-backed Kotlin source and Android instrumentation-test sources compiled, and the SQLite contract suite passed 7/7. The Gradle JVM unit-test task succeeds but is `NO-SOURCE` (zero JVM unit tests exist). The connected instrumentation task did not start any tests: the software emulator was still booting and Android rejected APK installation. Thus fresh Room creation, real Room migration execution/rollback, app launch, and visual UI checks remain unverified.

See [`REPAIR_VERIFICATION.md`](REPAIR_VERIFICATION.md) for commands, APK metadata, checksums, precise test results, emulator failure evidence, and outstanding risks. See [`tools/BUILD_INSTRUCTIONS.md`](tools/BUILD_INSTRUCTIONS.md) for portable toolchain provisioning/build steps.

The produced APK is debug-signed and debuggable; it is not a release artifact. Release signing remains user-controlled. No deployment or publishing was performed.

