# Recovery-required build artifacts

1. `gradle/wrapper/gradle-wrapper.jar` remains unavailable. It is a binary file and could not be transferred by the Dropbox text extraction route. Restore the exact Gradle 8.13 wrapper JAR through a byte-preserving transfer and verify its checksum.
2. `app/src/main/AndroidManifest.xml` is now a clearly labelled reconstruction based on the verified Hilt Application class, MainActivity, app label and theme. It is not claimed to be byte-for-byte identical to the original. Compare it against the original manifest or APK metadata before release.

The source remains staged under `recovered-v2.0.2/`, not integrated as the repository's active Gradle root. Until the wrapper JAR is restored, the manifest is reviewed, and the source is moved into a clean active project root, this branch is not a verified build candidate.