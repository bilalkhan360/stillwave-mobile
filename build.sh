#!/usr/bin/env bash
# Builds Stillwave into a signed, installable APK without Gradle.
#
# Requirements: JDK 17+, Android SDK (build-tools 34+, platform android-34), python3.
# Set JAVA_HOME / ANDROID_SDK_ROOT, or drop a portable SDK into ./toolchain.
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
BUILD="$ROOT/build"

VERSION_NAME="1.0.0"
VERSION_CODE="1"
OUT="$ROOT/Stillwave-${VERSION_NAME}.apk"

# ------------------------------------------------------------------ toolchain
if [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  for candidate in "$ROOT"/toolchain/jdk-*; do
    [ -x "$candidate/bin/javac" ] && JAVA_HOME="$candidate" && break
  done
fi
if [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  echo "error: no JDK found. Set JAVA_HOME to a JDK 17+ installation." >&2
  exit 1
fi
JAVA="$JAVA_HOME/bin/java"
JAVAC="$JAVA_HOME/bin/javac"
KEYTOOL="$JAVA_HOME/bin/keytool"

if [ -z "$ANDROID_SDK_ROOT" ] || [ ! -d "$ANDROID_SDK_ROOT/build-tools" ]; then
  if [ -d "$ROOT/toolchain/sdk/build-tools" ]; then
    ANDROID_SDK_ROOT="$ROOT/toolchain/sdk"
  fi
fi
if [ -z "$ANDROID_SDK_ROOT" ] || [ ! -d "$ANDROID_SDK_ROOT/build-tools" ]; then
  echo "error: no Android SDK found. Set ANDROID_SDK_ROOT." >&2
  exit 1
fi

BT="$(ls -d "$ANDROID_SDK_ROOT"/build-tools/* | sort -V | tail -1)"
ANDROID_JAR="$(ls -d "$ANDROID_SDK_ROOT"/platforms/android-*/android.jar | sort -V | tail -1)"

echo "==> jdk:         $JAVA_HOME"
echo "==> build-tools: $BT"

# ---------------------------------------------------------------------- brand
# The logo ships base64-encoded so the repository stays text-only.
if [ ! -f "$ROOT/brand/icon.jpg" ] && [ -f "$ROOT/brand/icon.jpg.b64" ]; then
  echo "==> decoding brand asset"
  python - "$ROOT/brand" <<'PY'
import base64, os, sys
d = sys.argv[1]
with open(os.path.join(d, "icon.jpg.b64")) as f:
    data = base64.b64decode(f.read())
with open(os.path.join(d, "icon.jpg"), "wb") as f:
    f.write(data)
PY
fi

echo "==> icons"
(cd "$ROOT" && "$JAVA" -Djava.awt.headless=true tools/MakeIcons.java)

# ---------------------------------------------------------------------- build
echo "==> cleaning"
python - "$BUILD" <<'PY'
import shutil, sys, os
b = sys.argv[1]
for name in ("gen", "classes", "dex"):
    shutil.rmtree(os.path.join(b, name), ignore_errors=True)
for name in ("res.zip", "base.apk", "aligned.apk", "classes.jar", "sources.txt"):
    try:
        os.remove(os.path.join(b, name))
    except OSError:
        pass
PY
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "==> aapt2 compile"
"$BT/aapt2" compile --dir "$APP/res" -o "$BUILD/res.zip"

echo "==> aapt2 link"
"$BT/aapt2" link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  --min-sdk-version 21 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME"

echo "==> javac"
find "$APP/src" "$BUILD/gen" -name '*.java' | while IFS= read -r f; do
  if command -v cygpath >/dev/null 2>&1; then
    printf '"%s"\n' "$(cygpath -m "$f")"
  else
    printf '"%s"\n' "$f"
  fi
done > "$BUILD/sources.txt"
"$JAVAC" -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -encoding UTF-8 -nowarn -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "==> d8"
"$JAVA_HOME/bin/jar" cf "$BUILD/classes.jar" -C "$BUILD/classes" .
"$JAVA" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
  --release --min-api 21 --lib "$ANDROID_JAR" --output "$BUILD/dex" "$BUILD/classes.jar"

echo "==> package dex"
python - "$BUILD/base.apk" "$BUILD/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
print("   added classes.dex")
PY

echo "==> zipalign"
"$BT/zipalign" -f 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

if [ ! -f "$BUILD/stillwave.jks" ]; then
  echo "==> generating signing key"
  "$KEYTOOL" -genkeypair -v \
    -keystore "$BUILD/stillwave.jks" \
    -alias stillwave \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass stillwave -keypass stillwave \
    -dname "CN=Stillwave, OU=Mobile, O=Stillwave, L=Unknown, ST=Unknown, C=US" >/dev/null 2>&1
fi

echo "==> signing"
rm -f "$OUT"
"$JAVA" -jar "$BT/lib/apksigner.jar" sign \
  --ks "$BUILD/stillwave.jks" \
  --ks-pass pass:stillwave \
  --key-pass pass:stillwave \
  --ks-key-alias stillwave \
  --min-sdk-version 21 \
  --out "$OUT" \
  "$BUILD/aligned.apk"

echo "==> verifying"
"$JAVA" -jar "$BT/lib/apksigner.jar" verify --print-certs "$OUT" | head -3

echo
echo "Built: $OUT"
ls -lh "$OUT" | awk '{print "Size: " $5}'
