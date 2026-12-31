#!/usr/bin/env bash
set -eu
export PATH="$ANDROID_HOME/build-tools/35.0.0:$ANDROID_HOME/platform-tools:$PATH"
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
lib="$GRADLE_HOME/lib"
mkdir -p build/assets build/testdex
cp build/sample.* build/assets/
java -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -classpath "$sdk:build/app.jar:$lib/kotlin-stdlib-2.0.20.jar" tests/Smoke.kt -d build/smoke.jar
d8 --min-api 28 --classpath build/app.jar --classpath "$lib/kotlin-stdlib-2.0.20.jar" --lib "$sdk" --output build/testdex build/smoke.jar
aapt2 link -I "$sdk" -A build/assets --manifest tests/AndroidManifest.xml -o build/test.apk
(cd build/testdex && zip -q ../test.apk classes.dex)
zipalign -f 4 build/test.apk build/alignedtest.apk
apksigner sign --ks build/test.jks --ks-pass pass:android --out build/Smoke.apk build/alignedtest.apk
if [ -n "${COMPILE_ONLY:-}" ]; then exit 0; fi
adb install build/Folio.apk
adb install build/Smoke.apk
adb shell am instrument -w jp.ichan.folio.tests/.Smoke | tee build/test.log
grep -q 'INSTRUMENTATION_CODE: -1' build/test.log
