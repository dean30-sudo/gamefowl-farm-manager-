#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd -- "$SCRIPT_DIR/.." && pwd)"
ROOT="${ROOT:-$PROJECT_DIR/.gfm-build-env}"
TOOLS="$ROOT/tools"
SDK="$ROOT/Android/Sdk"
LOGS="$ROOT/evidence"
mkdir -p "$TOOLS" "$SDK" "$LOGS"

JAVA_BIN="$(command -v java)"
JAVAC_BIN="$(command -v javac)"
JAVA_MAJOR="$("$JAVA_BIN" -version 2>&1 | sed -n '1s/.*version "\([0-9]*\).*/\1/p')"
if [[ -z "$JAVA_MAJOR" || "$JAVA_MAJOR" -lt 17 || -z "$JAVAC_BIN" ]]; then
  echo "ERROR: AGP 8.13 requires JDK 17+; a JDK (java and javac) was not verified." >&2
  exit 2
fi

# Official Gradle distribution and its matching official SHA-256 sidecar.
GRADLE_ZIP="$TOOLS/gradle-8.13-bin.zip"
curl --fail --location --retry 2 --show-error --progress-bar \
  https://services.gradle.org/distributions/gradle-8.13-bin.zip -o "$GRADLE_ZIP"
curl --fail --location --retry 2 --show-error --silent \
  https://services.gradle.org/distributions/gradle-8.13-bin.zip.sha256 \
  -o "$GRADLE_ZIP.sha256"
GRADLE_EXPECTED="$(awk '{print $1}' "$GRADLE_ZIP.sha256")"
[[ "$GRADLE_EXPECTED" =~ ^[0-9a-fA-F]{64}$ ]] || { echo "ERROR: invalid Gradle checksum sidecar" >&2; exit 3; }
printf '%s  %s\n' "$GRADLE_EXPECTED" "$GRADLE_ZIP" | sha256sum --check --status
sha256sum "$GRADLE_ZIP" | tee "$LOGS/gradle_distribution_sha256.txt"
unzip -q -o "$GRADLE_ZIP" -d "$TOOLS"

# Official Android Studio command-line-tools package; hash published by Android Developers.
ANDROID_CLI_ZIP="$TOOLS/commandlinetools-linux-15859902_latest.zip"
curl --fail --location --retry 2 --show-error --progress-bar \
  https://dl.google.com/android/repository/commandlinetools-linux-15859902_latest.zip \
  -o "$ANDROID_CLI_ZIP"
ANDROID_CLI_EXPECTED="4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583"
printf '%s  %s\n' "$ANDROID_CLI_EXPECTED" "$ANDROID_CLI_ZIP" | sha256sum --check --status
sha256sum "$ANDROID_CLI_ZIP" | tee "$LOGS/android_cli_tools_sha256.txt"
TMP="$TOOLS/cmdline-tools-extract"
rm -rf "$TMP"
mkdir -p "$TMP" "$SDK/cmdline-tools"
unzip -q "$ANDROID_CLI_ZIP" -d "$TMP"
rm -rf "$SDK/cmdline-tools/latest"
mkdir -p "$SDK/cmdline-tools/latest"
cp -a "$TMP/cmdline-tools/." "$SDK/cmdline-tools/latest/"
rm -rf "$TMP"

export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$JAVAC_BIN")")")"
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$SDKMANAGER" ]]; then echo "ERROR: sdkmanager missing after official tools extraction" >&2; exit 4; fi

# Accept only the SDK license prompts required for these requested SDK packages.
set +o pipefail
yes | "$SDKMANAGER" --sdk_root="$SDK" --licenses 2>&1 | tee "$LOGS/android_sdk_licenses.log"
set -o pipefail
"$SDKMANAGER" --sdk_root="$SDK" --install \
  'platforms;android-36' 'build-tools;36.0.0' 'platform-tools' \
  2>&1 | tee "$LOGS/android_sdk_install.log"

cat > "$TOOLS/environment.sh" <<EOF
export JAVA_HOME="$JAVA_HOME"
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
export PATH="$TOOLS/gradle-8.13/bin:$SDK/platform-tools:$SDK/cmdline-tools/latest/bin:\$PATH"
EOF
chmod 0644 "$TOOLS/environment.sh"

{
  echo "java:"; "$JAVA_BIN" -version 2>&1
  echo "javac:"; "$JAVAC_BIN" -version 2>&1
  echo "gradle:"; "$TOOLS/gradle-8.13/bin/gradle" --version
  echo "sdkmanager:"; "$SDKMANAGER" --version
  echo "installed SDK packages:"; "$SDKMANAGER" --sdk_root="$SDK" --list_installed
} 2>&1 | tee "$LOGS/toolchain_versions.txt"

