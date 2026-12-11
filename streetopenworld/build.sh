#!/usr/bin/env bash
# Builds StreetOpenWorld.apk without Gradle.
# Needs: JDK 17+, Android SDK with build-tools 35.0.0 and platforms/android-34.
set -euo pipefail
# hide the "Picked up ..._OPTIONS" lines the JVM prints in some environments
exec 2> >(grep -v '^Picked up ' >&2)

SDK="${ANDROID_HOME:-$HOME/android/sdk}"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-34/android.jar"
cd "$(dirname "$0")"

rm -rf build
mkdir -p build/classes build/dex

echo "== resources"
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o build/base.apk build/res.zip

echo "== java"
if ! javac --release 8 -encoding UTF-8 -Xlint:all -Xlint:-options -Xlint:-deprecation \
        -cp "$JAR" -d build/classes $(find src -name '*.java') > build/javac.log 2>&1; then
    grep -v '^Picked up ' build/javac.log || true
    echo "javac failed" >&2
    exit 1
fi
grep -v '^Picked up ' build/javac.log || true

echo "== dex"
(cd build/classes && jar cf ../classes.jar .)
"$BT/d8" --release --min-api 26 --lib "$JAR" --output build/dex build/classes.jar

echo "== package"
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

if [ ! -f key.jks ]; then
    echo "WARNING: key.jks not found - creating a NEW key. An APK signed with it can not update" >&2
    echo "         an installed QuestPad that was signed with the old key." >&2
    keytool -genkeypair -keystore key.jks -alias k -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass questpad -keypass questpad -dname "CN=StreetOpenWorld" > /dev/null
fi
"$BT/apksigner" sign --ks key.jks --ks-key-alias k --ks-pass pass:questpad --key-pass pass:questpad --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --out StreetOpenWorld.apk build/aligned.apk
"$BT/apksigner" verify StreetOpenWorld.apk
echo "BUILT $(pwd)/StreetOpenWorld.apk ($(du -k StreetOpenWorld.apk | cut -f1) KB)"
