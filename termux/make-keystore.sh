#!/data/data/com.termux/files/usr/bin/bash
# Creates the RELEASE keystore ONCE. Run:  bash termux/make-keystore.sh
# It is stored in your home folder (not in the project), together with ~/koobkit-keystore.properties.
# !!! BACK UP both files (and write the passwords down) OUTSIDE the phone: if you lose this key you can NEVER update the app
# for the people who installed a release build signed with it.
set -e
export JAVA_HOME="$PREFIX/lib/jvm/java-17-openjdk"
KS="$HOME/koobkit-release.jks"
PROPS="$HOME/koobkit-keystore.properties"
if [ -f "$KS" ]; then echo "Keystore already exists: $KS (not touching it)"; exit 0; fi
read -r -s -p "Choose a keystore password (min 6 characters): " PASS; echo
read -r -s -p "Repeat it: " PASS2; echo
[ "$PASS" = "$PASS2" ] || { echo "Passwords differ."; exit 1; }
"$JAVA_HOME/bin/keytool" -genkeypair -v -keystore "$KS" -alias koobkit -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "$PASS" -keypass "$PASS" -dname "CN=KoobKit, O=SomNova Developer Team, C=SO"
cat > "$PROPS" <<EOF
storeFile=$KS
storePassword=$PASS
keyAlias=koobkit
keyPassword=$PASS
EOF
chmod 600 "$PROPS" "$KS"
echo
echo "Done. Back up these two files somewhere safe (cloud / PC):"
echo "  $KS"
echo "  $PROPS"
