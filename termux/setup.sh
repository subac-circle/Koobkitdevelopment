#!/data/data/com.termux/files/usr/bin/bash
# One-time setup for building koobkit in Termux. Run:  bash termux/setup.sh
set -e

echo "==> Installing packages"
pkg update -y
pkg install -y openjdk-17 wget unzip git zip
pkg install -y aapt2 || echo "WARNING: could not install aapt2 package"

export JAVA_HOME="$PREFIX/lib/jvm/java-17-openjdk"
export ANDROID_HOME="$HOME/android-sdk"

echo "==> Gradle 8.9"
mkdir -p "$HOME/gradle"
if [ ! -d "$HOME/gradle/gradle-8.9" ]; then
  wget -q --show-progress -O "$HOME/gradle/gradle-8.9-bin.zip" \
    https://services.gradle.org/distributions/gradle-8.9-bin.zip
  unzip -q "$HOME/gradle/gradle-8.9-bin.zip" -d "$HOME/gradle"
fi

echo "==> Android command-line tools"
mkdir -p "$ANDROID_HOME/cmdline-tools"
if [ ! -d "$ANDROID_HOME/cmdline-tools/latest" ]; then
  wget -q --show-progress -O "$HOME/cmdline-tools.zip" \
    https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q "$HOME/cmdline-tools.zip" -d "$ANDROID_HOME/cmdline-tools"
  mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi

SDKM="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
yes | "$SDKM" --sdk_root="$ANDROID_HOME" --licenses > /dev/null || true
"$SDKM" --sdk_root="$ANDROID_HOME" "platforms;android-35" "build-tools;35.0.0"

echo "==> Gradle user settings (aapt2 from Termux, memory limit)"
mkdir -p "$HOME/.gradle"
GP="$HOME/.gradle/gradle.properties"
touch "$GP"
grep -q "aapt2FromMavenOverride" "$GP" || echo "android.aapt2FromMavenOverride=$PREFIX/bin/aapt2" >> "$GP"
grep -q "org.gradle.jvmargs" "$GP" || echo "org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8" >> "$GP"

echo
echo "Done. aapt2 version:"
"$PREFIX/bin/aapt2" version || true
echo "Now run:  bash termux/build.sh"
