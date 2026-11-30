# Remaining recovery and build validation items

## Restored
- `gradle/wrapper/gradle-wrapper.jar` has been added from the official Gradle repository tag `v8.13.0`.
- Its Git blob SHA is `9bbc975c742b298b441bfb90dbc124400a3751b9`, identical to the upstream Gradle v8.13.0 wrapper JAR blob.
- `gradlew` now has Git executable mode `100755`.

This is an official upstream wrapper JAR replacement, not a byte-for-byte verification against the original ZIP's binary entry. The project distribution URL and checksum remain pinned in `gradle-wrapper.properties`.

## Still outstanding
1. `app/src/main/AndroidManifest.xml` is a clearly labelled reconstruction based on the verified Hilt Application class, MainActivity, app label and theme. It is valid XML and references existing resources, but it is not claimed to be byte-for-byte identical to the original manifest. Compare it against the original APK/source before release.
2. The raw Dropbox ZIP bytes have not been downloaded, so the SHA-256 sidecar value has not been independently recomputed. The extracted UTF-8 source text was compared against GitHub for 12 source/project files plus seven additional critical files; all comparisons matched.
3. The recovered source remains staged under `recovered-v2.0.2/`, not integrated as the repository's active Gradle root.
4. No fresh Gradle build, Room/KSP compile, instrumentation run, APK build, or device test has been performed on the current hardening branch.

Do not describe the branch as build-verified until a clean build and runtime verification complete.