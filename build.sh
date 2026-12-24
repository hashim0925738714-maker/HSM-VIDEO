#!/bin/bash
set -e
cd "$(dirname "$0")"

# Portable: works locally (~/workspace/android-tools) and on GitHub Actions
# (ANDROID_HOME / ANDROID_SDK_ROOT + JAVA_HOME from setup-java).
if [ -n "$ANDROID_HOME" ]; then SDK="$ANDROID_HOME";
elif [ -n "$ANDROID_SDK_ROOT" ]; then SDK="$ANDROID_SDK_ROOT";
else SDK=~/workspace/android-tools/sdk; fi

if [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  if [ -x ~/workspace/android-tools/jdk17/bin/javac ]; then
    JAVA_HOME=~/workspace/android-tools/jdk17
  fi
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# Pick newest installed build-tools, prefer 34.0.0 / android-14 layout
if [ -d "$SDK/build-tools/34.0.0" ]; then BT="$SDK/build-tools/34.0.0";
elif [ -d "$SDK/build-tools/android-14" ]; then BT="$SDK/build-tools/android-14";
else BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)"; fi

if [ -f "$SDK/platforms/android-34/android.jar" ]; then AJAR="$SDK/platforms/android-34/android.jar";
else AJAR="$(ls "$SDK"/platforms/*/android.jar 2>/dev/null | sort -V | tail -1)"; fi

echo "SDK=$SDK BT=$BT AJAR=$AJAR JAVA_HOME=$JAVA_HOME"
[ -x "$BT/aapt2" ] || { echo "aapt2 not found in $BT"; exit 1; }
[ -f "$AJAR" ] || { echo "android.jar not found: $AJAR"; exit 1; }

rm -rf build && mkdir -p build/classes build/dex
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$AJAR" --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 34 build/res.zip
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -cp "$AJAR" -d build/classes $(find src -name "*.java")
"$JAVA_HOME/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --lib "$AJAR" --min-api 26 --output build/dex $(find build/classes -name '*.class')
cd build/dex && python3 -c "import zipfile; z=zipfile.ZipFile('../unsigned.apk','a',zipfile.ZIP_DEFLATED); z.write('classes.dex'); z.close()" && cd ../..
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [ ! -f debug.keystore ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=HSM,C=SD"
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --out HSM-VIDEO.apk build/aligned.apk
"$BT/apksigner" verify --print-certs HSM-VIDEO.apk | head -3
"$BT/aapt2" dump badging HSM-VIDEO.apk | head -5
ls -lh HSM-VIDEO.apk
