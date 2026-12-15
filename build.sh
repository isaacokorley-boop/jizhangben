#!/usr/bin/env bash
# 记账本手工编译：javac + d8 + aapt2 + zipalign + apksigner（无 Gradle 依赖）
# 需要：JDK 17+、Android SDK build-tools、platform android.jar
# 用法：ANDROID_JAR=/path/android.jar BUILD_TOOLS=/path/build-tools ./build.sh
set -euo pipefail
cd "$(dirname "$0")"
AJ="${ANDROID_JAR:?请设置 ANDROID_JAR}"
BT="${BUILD_TOOLS:?请设置 BUILD_TOOLS}"
rm -rf build; mkdir -p build/classes build/gen
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
"$BT/aapt2" link -I "$AJ" --manifest app/src/main/AndroidManifest.xml \
  --java build/gen build/res.zip -o build/base.apk
javac -encoding UTF-8 -source 17 -target 17 -cp "$AJ" -d build/classes \
  $(find app/src/main/java build/gen -name '*.java')
jar cf build/classes.jar -C build/classes .
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$AJ" \
  --output build build/classes.jar
python3 -c "
import zipfile,shutil
shutil.copy('build/base.apk','build/packed.apk')
with zipfile.ZipFile('build/packed.apk','a',zipfile.ZIP_DEFLATED) as z:
    z.write('build/classes.dex','classes.dex')"
"$BT/zipalign" -f 4 build/packed.apk build/aligned.apk
PASS=$(cat keystore/keystore.pass)
java -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool sign \
  --ks keystore/jizhangben.jks --ks-key-alias jizhangben \
  --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --out build/jizhangben.apk build/aligned.apk
echo "OK => build/jizhangben.apk"
