set -e
SDK=~/android/sdk; BT=$SDK/build-tools/35.0.0; JAR=$SDK/platforms/android-34/android.jar
cd "$(dirname "$0")"; rm -rf build; mkdir -p build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml -o build/base.apk build/res.zip
javac --release 8 -cp $JAR -d build/classes $(find src -name '*.java') 2>&1 | grep -v JAVA_TOOL || true
(cd build/classes && jar cf ../classes.jar .)
$BT/d8 --min-api 29 --lib $JAR --output build/dex build/classes.jar
cp build/base.apk build/u.apk; (cd build/dex && zip -q ../u.apk classes.dex)
$BT/zipalign -f 4 build/u.apk build/a.apk
[ -f key.jks ] || keytool -genkeypair -keystore key.jks -alias k -keyalg RSA -validity 10000 -storepass questpad -keypass questpad -dname CN=QuestPad 2>/dev/null
$BT/apksigner sign --ks key.jks --ks-pass pass:questpad --out QuestPad.apk build/a.apk
echo BUILT
