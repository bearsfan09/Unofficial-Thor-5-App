#!/bin/bash
# Builds Thor5App.apk with only the Android SDK (no Gradle). Needs ANDROID_HOME, a JDK.
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-/opt/android}; BT=$SDK/build-tools/35.0.0; JAR=$SDK/platforms/android-35/android.jar
rm -rf build; mkdir -p build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/unsigned.apk -I $JAR --manifest AndroidManifest.xml build/res.zip --java build/gen --min-sdk-version 29 --target-sdk-version 35
javac -source 11 -target 11 -nowarn -Xlint:-options -cp $JAR -d build/classes $(find src build/gen -name '*.java')
$BT/d8 --release --min-api 29 --lib $JAR --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -qj ../unsigned.apk classes.dex)
$BT/zipalign -f -p 4 build/unsigned.apk build/aligned.apk
KS=${KEYSTORE:-thor5.keystore}
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass thor5gallery -keypass thor5gallery -alias thor5 -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Thor5 Gallery" >/dev/null 2>&1
$BT/apksigner sign --ks "$KS" --ks-pass pass:thor5gallery --key-pass pass:thor5gallery --out Thor5App.apk build/aligned.apk
$BT/apksigner verify Thor5App.apk && ls -la Thor5App.apk
