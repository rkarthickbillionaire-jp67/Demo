#!/usr/bin/env bash
set -euo pipefail
export PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH"
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
if [[ -z "${GRADLE_HOME:-}" || ! -e "$GRADLE_HOME/lib/kotlin-stdlib-2.0.20.jar" ]]; then GRADLE_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v gradle)")")")"; fi
lib="$GRADLE_HOME/lib"
out=build
mkdir -p "$out"
java -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -jvm-target 1.8 -classpath "$sdk:$lib/kotlin-stdlib-2.0.20.jar" app/src/main/java -d "$out/app.jar"
aapt2 compile --dir app/src/main/res -o build/res.zip
aapt2 link -I "$sdk" --manifest app/src/main/AndroidManifest.xml -o build/base.apk build/res.zip
d8 --min-api 28 --lib "$sdk" --output build build/app.jar "$lib/kotlin-stdlib-2.0.20.jar"
(cd build && zip -q base.apk classes.dex)
zipalign -f 4 build/base.apk build/aligned.apk
if [ ! -f build/test.jks ]; then
 keytool -genkeypair -keystore build/test.jks -storepass android -keypass android -alias folio -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Folio Test"
fi
apksigner sign --ks build/test.jks --ks-pass pass:android --out build/Folio.apk build/aligned.apk
apksigner verify --verbose build/Folio.apk
aapt dump badging build/Folio.apk | head -n 8 || true
