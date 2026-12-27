#!/data/data/com.termux/files/usr/bin/bash
# Builds the signed RELEASE APK:  bash termux/release.sh   (needs bash termux/make-keystore.sh once)
set -o pipefail
cd "$(dirname "$0")/.."
if [ ! -f "$HOME/koobkit-keystore.properties" ]; then
  echo "No release key yet. Run first:  bash termux/make-keystore.sh"; exit 1
fi
export JAVA_HOME="$PREFIX/lib/jvm/java-17-openjdk"
export ANDROID_HOME="$HOME/android-sdk"
export PATH="$HOME/gradle/gradle-8.9/bin:$PATH"
[ -f "$HOME/google-services.json" ] && cp "$HOME/google-services.json" app/google-services.json
gradle --no-daemon assembleRelease 2>&1 | tee build-release.log
if [ "${PIPESTATUS[0]}" -ne 0 ]; then
  echo "================ RELEASE BUILD FAILED ================"
  grep -E "^e: |What went wrong|Execution failed|Could not|FAILED" -A4 build-release.log | head -60
  exit 1
fi
APK="app/build/outputs/apk/release/app-release.apk"
echo "================ RELEASE BUILD OK ================"
ls -la "$APK"
if [ -d "$HOME/storage/downloads" ]; then
  cp "$APK" "$HOME/storage/downloads/koobkit-release.apk"
  echo "Copied to Downloads/koobkit-release.apk"
fi
