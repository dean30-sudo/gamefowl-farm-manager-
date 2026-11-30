# Recovery-required build artifacts

The following artifacts were not safely recoverable through Dropbox text extraction and are intentionally absent from this implementation branch:

1. `app/src/main/AndroidManifest.xml`: XML tag extraction was lossy and produced whitespace-only content. The invalid extracted file was deleted from this branch rather than allowing a misleading build input. Restore the exact original manifest through a byte-preserving transfer or create a clearly labelled reconstruction and review it before use.
2. `gradle/wrapper/gradle-wrapper.jar`: binary file; not transferred by the text extraction route. Restore the exact Gradle 8.13 wrapper JAR from the original archive or official Gradle source, then verify its checksum.

Until both are restored and the source is integrated at the active project root, this branch is a source-review/hardening staging branch, not a buildable project.