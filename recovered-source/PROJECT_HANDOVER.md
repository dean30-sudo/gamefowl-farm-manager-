# v2.0.2 repair handover

The source package is a repair of the supplied Gamefowl Farm Manager project, not a replacement app. The exact input archive was retained untouched outside this source tree. The working copy includes the existing Android/Kotlin/Compose/Room architecture, aggregate assignment/outcome persistence, observation-only feeding behavior, and scope exclusions recorded in `SOURCE_INVENTORY.md` and `SOURCE_CHANGELOG.md`. The aggregate assignment and hatch-outcome APIs are wired into the Hatch UI. Legacy hatch-batch/cohort workflows remain distinct; per-egg CRUD was not reintroduced.

A pinned Gradle 8.13 wrapper and official-source environment provisioner are included. Debug APK assembly and Kotlin/Room-KSP compilation succeeded, and the SQLite contract tests passed 7/7. However, the emulator never completed boot; its explicit `adb install` response was `Error: device is still booting`, and the connected instrumentation task started zero tests. Do not infer fresh Room database or Room migration success from the SQLite preflight suite. The new Android instrumentation test sources compile but did not execute.

This work copy is **not release-ready**. Burmese localization, complete backup/restore validation, several acceptance-level C-07/C-10 workflows, UI/runtime accessibility checks, and full Android Room/device testing remain incomplete. The APK is debug-signed and has no release credentials. See `REPAIR_VERIFICATION.md` for the exact evidence and limitations and `tools/BUILD_INSTRUCTIONS.md` for reproducible build steps.

