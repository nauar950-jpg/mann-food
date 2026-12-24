#!/bin/bash
# Build four independent role APKs for MANN Food.
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="$HOME/workspace/tools/jdk"
BT="$HOME/workspace/tools/android-sdk/build-tools/34.0.0"
AJAR="$HOME/workspace/tools/android-sdk/platforms/android-34/android.jar"
export PATH="$JAVA_HOME/bin:$BT:$PATH"

BASE_URL="https://muse.ai/s/ttbyq-twsyl-mt-m-swry-xsz7b810xojxnxw/uTWpqETHcA8Z-6TWA05UWt78AT6S221zdJQFWN6PPeM"

python3 generate_icons.py
mkdir -p releases

# Regression tests for iframe URL safety (space.hatch.invalid, localhost,
# private/reserved addresses, and confirmed public HTTPS hosts).
rm -rf build/tests
mkdir -p build/tests
javac -encoding UTF-8 -d build/tests \
  src/com/mannfood/app/FrameUrlValidator.java \
  tests/com/mannfood/app/FrameUrlValidatorTest.java
java -cp build/tests com.mannfood.app.FrameUrlValidatorTest

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=MANN Food,C=SY" >/dev/null 2>&1
fi

# flavor|app name|package|role|color|output file
FLAVORS=(
  "customer|MANN Food|com.mannfood.customer|customer|#0b7a43|MANN-Food-Customer.apk"
  "restaurant|MANN Restaurant|com.mannfood.restaurant|restaurant|#d84315|MANN-Restaurant.apk"
  "driver|MANN Driver|com.mannfood.driver|driver|#0d47a1|MANN-Driver.apk"
  "admin|MANN Admin|com.mannfood.admin|admin|#0f172a|MANN-Admin.apk"
)

for entry in "${FLAVORS[@]}"; do
  IFS='|' read -r flavor app_name package role color output <<< "$entry"
  url="${BASE_URL}?app=${role}#app=${role}"
  work="build/${flavor}"
  rm -rf "$work"
  mkdir -p "$work/classes" "$work/dex" "$work/gen" "$work/src/com/mannfood/app" "$work/res"

  cp -R "flavors/${flavor}/res/." "$work/res/"
  mkdir -p "$work/res/values"
  cp res/values/styles.xml "$work/res/values/styles.xml"

  sed -e "s|__PACKAGE__|${package}|g" -e "s|__APP_NAME__|${app_name}|g" \
    AndroidManifest.template.xml > "$work/AndroidManifest.xml"
  user_agent="MANNFood/1.4 role=${role}"
  sed -e "s|__APP_URL__|${url}|g" -e "s|__APP_NAME__|${app_name}|g" -e "s|__APP_COLOR__|${color}|g" -e "s|__APP_ROLE__|${role}|g" -e "s|__APP_USER_AGENT__|${user_agent}|g" \
    src/com/mannfood/app/MainActivity.java > "$work/src/com/mannfood/app/MainActivity.java"
  cp src/com/mannfood/app/FrameUrlValidator.java "$work/src/com/mannfood/app/FrameUrlValidator.java"

  aapt2 compile --dir "$work/res" -o "$work/res.zip"
  aapt2 link -o "$work/unsigned.apk" -I "$AJAR" --manifest "$work/AndroidManifest.xml" \
    "$work/res.zip" --java "$work/gen"
  javac -encoding UTF-8 -source 8 -target 8 -cp "$AJAR" -d "$work/classes" \
    "$work/src/com/mannfood/app/MainActivity.java" \
    "$work/src/com/mannfood/app/FrameUrlValidator.java"
  d8 --lib "$AJAR" --min-api 24 --output "$work/dex" "$work"/classes/com/mannfood/app/*.class
  python3 - "$work" <<'PY'
import sys, zipfile
work = sys.argv[1]
with zipfile.ZipFile(f"{work}/unsigned.apk", "a", zipfile.ZIP_DEFLATED) as z:
    z.write(f"{work}/dex/classes.dex", "classes.dex")
PY
  zipalign -f 4 "$work/unsigned.apk" "$work/aligned.apk"
  apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
    --out "releases/${output}" "$work/aligned.apk"
  echo "BUILT releases/${output} (${package}, ?app=${role}#app=${role}, UA=MANNFood/1.4 role=${role}, v1.4/5)"
done

echo "BUILD OK: 4 role APKs in releases/"
