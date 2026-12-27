#!/data/data/com.termux/files/usr/bin/bash
# Build the debug APK. Run from anywhere:  bash termux/build.sh
set -o pipefail
cd "$(dirname "$0")/.."

# The project folder is now ~/koobkit (it was ~/egerony): bring the secrets (local.properties) over once.
if [ ! -f local.properties ] && [ -f "$HOME/egerony/local.properties" ]; then
  cp "$HOME/egerony/local.properties" local.properties
  echo "local.properties copied from ~/egerony"
fi

export JAVA_HOME="$PREFIX/lib/jvm/java-17-openjdk"
export ANDROID_HOME="$HOME/android-sdk"
export PATH="$HOME/gradle/gradle-8.9/bin:$PATH"

# Firebase: keep google-services.json in your home folder (~/google-services.json)
if [ -f "$HOME/google-services.json" ]; then
  cp "$HOME/google-services.json" app/google-services.json
  echo "Firebase: google-services.json found (push enabled)"
else
  echo "Firebase: ~/google-services.json not found (push disabled)"
fi

gradle --no-daemon assembleDebug 2>&1 | tee build.log
STATUS=$?

if [ $STATUS -ne 0 ]; then
  echo
  echo "================ BUILD FAILED ================"
  echo "Errors (copy this and send it):"
  grep -E "^e: |error:|What went wrong|Execution failed|Could not|FAILED" -A4 build.log | head -80
  echo "Full log saved in: $(pwd)/build.log"
  exit 1
fi

APK="app/build/outputs/apk/debug/app-debug.apk"
echo
echo "================ BUILD OK ================"
ls -la "$APK"
if [ -d "$HOME/storage/downloads" ]; then
  VN=$(grep -m1 versionName app/build.gradle.kts | sed 's/[^0-9.]//g')
  cp "$APK" "$HOME/storage/downloads/koobkit.apk"
  cp "$APK" "$HOME/storage/downloads/koobkit-$VN.apk"
  echo "Copied to Downloads/koobkit.apk and Downloads/koobkit-$VN.apk - send koobkit-$VN.apk to the testers (same signing key, so it updates over the old one)."
else
  echo "Run 'termux-setup-storage' once to copy the APK to Downloads."
fi
