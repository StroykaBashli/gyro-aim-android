#!/usr/bin/env bash
set -euo pipefail
SDK=/home/nikvaisis/Android/Sdk
BT=$SDK/build-tools/34.0.0
PLAT=$SDK/platforms/android-34/android.jar
PROJ=/home/nikvaisis/gyro-mod/GyroAim
ROOT=/home/nikvaisis/gyro-mod
BUILD=$PROJ/build
VERSION=$(python3 -c "import re;print(re.search(r'android:versionName=\"([^\"]+)\"', open('$PROJ/AndroidManifest.xml').read()).group(1))")

echo "== manifest invariants =="
python3 "$ROOT/tests/check_invariants.py"

echo "== unit tests =="
rm -rf "$ROOT/.test-classes"
mkdir -p "$ROOT/.test-classes"
javac -source 1.8 -target 1.8 -d "$ROOT/.test-classes" \
  "$PROJ/src/com/gyroaim/GyroMath.java" \
  "$PROJ/src/com/gyroaim/GyroCalibration.java" \
  "$PROJ/src/com/gyroaim/GyroFusion.java" \
  "$PROJ/src/com/gyroaim/TargetMatcher.java" \
  "$PROJ/src/com/gyroaim/SwipeZones.java" \
  "$PROJ/src/com/gyroaim/DeviceProfile.java" \
  "$ROOT/tests/GyroMathTest.java"
java -cp "$ROOT/.test-classes" GyroMathTest
javac -source 1.8 -target 1.8 -cp "$ROOT/.test-classes" -d "$ROOT/.test-classes" "$ROOT/tests/PipelineSimulationTest.java"
java -cp "$ROOT/.test-classes" PipelineSimulationTest

rm -rf "$BUILD/gen" "$BUILD/obj" "$BUILD/apk"
mkdir -p "$BUILD/gen" "$BUILD/obj" "$BUILD/apk"

echo "== aapt2 compile =="
$BT/aapt2 compile --dir "$PROJ/res" -o "$BUILD/apk/res.zip"

echo "== aapt2 link =="
$BT/aapt2 link -o "$BUILD/apk/base.apk" \
  -I "$PLAT" \
  --manifest "$PROJ/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  "$BUILD/apk/res.zip"

echo "== javac =="
find "$PROJ/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
javac -source 1.8 -target 1.8 \
  -classpath "$PLAT" \
  -d "$BUILD/obj" \
  @"$BUILD/sources.txt"

echo "== d8 =="
$BT/d8 --lib "$PLAT" --output "$BUILD/apk" $(find "$BUILD/obj" -name "*.class")

echo "== zip classes.dex into apk =="
(cd "$BUILD/apk" && zip -u -q base.apk classes.dex)

echo "== zipalign =="
sync
$BT/zipalign -f -p 4 "$BUILD/apk/base.apk" "$BUILD/apk/aligned.apk"

echo "== keystore =="
KEY="$ROOT/gyroaim.keystore"
if [ ! -f "$KEY" ]; then
  keytool -genkeypair -v -keystore "$KEY" -storepass gyroaim -keypass gyroaim \
    -alias gyroaim -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=GyroAim, OU=Dev, O=GyroAim, L=NA, S=NA, C=US"
fi

echo "== apksigner =="
$BT/apksigner sign --ks "$KEY" --ks-pass pass:gyroaim --key-pass pass:gyroaim \
  --out "$PROJ/GyroAim.apk" "$BUILD/apk/aligned.apk"

echo "== verify =="
$BT/apksigner verify "$PROJ/GyroAim.apk"

echo "== release =="
mkdir -p "$ROOT/release"
cp "$PROJ/GyroAim.apk" "$ROOT/release/GyroAim-v$VERSION.apk"
cp "$PROJ/README.txt" "$PROJ/CHANGELOG.txt" "$ROOT/release/"
(cd "$ROOT/release" && sha256sum "GyroAim-v$VERSION.apk" > SHA256SUMS.txt)

echo "== DONE =="
ls -lh "$ROOT/release/GyroAim-v$VERSION.apk"
cat "$ROOT/release/SHA256SUMS.txt"
