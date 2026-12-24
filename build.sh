#!/bin/bash
set -e
cd "$(dirname "$0")"
TOOLS=~/workspace/android-tools
export JAVA_HOME=$TOOLS/jdk17
export PATH=$JAVA_HOME/bin:$PATH
BT=$TOOLS/sdk/build-tools/android-14
AJAR=$TOOLS/sdk/platforms/android-34/android.jar
chmod -R +x $BT $JAVA_HOME/bin
rm -rf build && mkdir -p build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/unsigned.apk -I $AJAR --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 34 build/res.zip
$JAVA_HOME/bin/javac -encoding UTF-8 -source 8 -target 8 -cp $AJAR -d build/classes $(find src -name "*.java")
$JAVA_HOME/bin/java -cp $BT/lib/d8.jar com.android.tools.r8.D8 --lib $AJAR --min-api 26 --output build/dex $(find build/classes -name '*.class')
cd build/dex && python3 -c "import zipfile; z=zipfile.ZipFile('../unsigned.apk','a',zipfile.ZIP_DEFLATED); z.write('classes.dex'); z.close()" && cd ../..
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
if [ ! -f debug.keystore ]; then
  $JAVA_HOME/bin/keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=HSM,C=SD"
fi
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --out HSM-VIDEO.apk build/aligned.apk
$BT/apksigner verify --print-certs HSM-VIDEO.apk | head -3
$BT/aapt2 dump badging HSM-VIDEO.apk | head -5
ls -lh HSM-VIDEO.apk
