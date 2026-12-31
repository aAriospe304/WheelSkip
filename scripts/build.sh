#!/usr/bin/env bash
# WheelSkip 无 Gradle 构建脚本：只用 Android SDK 自带工具 + JDK 17 直接出 APK。
# 用法：bash scripts/build.sh          # 主版本
#       bash scripts/build.sh hongguo  # 红果短剧专用版
#
# 注意：Windows 下 MSYS 不做路径转换，这里统一用 D:/... 这种「混合路径」传给原生工具。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd -W 2>/dev/null || pwd)"
FLAVOR="${1:-main}"

# ---------- 找 SDK ----------
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  for cand in "D:/Android/android-sdk" "$HOME/Android/Sdk" "/usr/lib/android-sdk" "$HOME/Library/Android/sdk"; do
    if [ -d "$cand" ]; then SDK="$cand"; break; fi
  done
fi
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  echo "找不到 Android SDK，请设置 ANDROID_HOME" >&2
  exit 1
fi

BT_NAME="$(ls -1 "$SDK/build-tools" | sort -V | tail -1)"
BT="$SDK/build-tools/$BT_NAME"
PLATFORM="android-33"
[ -d "$SDK/platforms/$PLATFORM" ] || PLATFORM="$(ls -1 "$SDK/platforms" | sort -V | tail -1)"
PLATFORM_JAR="$SDK/platforms/$PLATFORM/android.jar"

AAPT2="$BT/aapt2"
[ -f "$AAPT2.exe" ] && AAPT2="$AAPT2.exe"
ZIPALIGN="$BT/zipalign"
[ -f "$ZIPALIGN.exe" ] && ZIPALIGN="$ZIPALIGN.exe"

# ---------- 找 JDK 17 ----------
find_jdk() {
  for cand in "${JDK_HOME:-}" "${JAVA_HOME:-}" "D:/旧档/newjava" \
              "C:/Program Files/Java/jdk-17" "C:/Program Files/Eclipse Adoptium/jdk-17" \
              "C:/Program Files/Android/Android Studio/jbr" "$HOME/.jdks/temurin-17"; do
    if [ -n "$cand" ] && { [ -f "$cand/bin/javac.exe" ] || [ -f "$cand/bin/javac" ]; }; then
      echo "$cand"; return
    fi
  done
  echo ""
}
JDK="$(find_jdk)"
if [ -z "$JDK" ]; then
  echo "找不到 JDK 17（需要 javac/keytool），请设置 JDK_HOME" >&2
  exit 1
fi
JAVA="$JDK/bin/java"
JAVAC="$JDK/bin/javac"
KEYTOOL="$JDK/bin/keytool"
JAR="$JDK/bin/jar"
[ -f "$JAVA.exe" ] && JAVA="$JAVA.exe"
[ -f "$JAVAC.exe" ] && JAVAC="$JAVAC.exe"
[ -f "$KEYTOOL.exe" ] && KEYTOOL="$KEYTOOL.exe"
[ -f "$JAR.exe" ] && JAR="$JAR.exe"

echo "SDK         = $SDK"
echo "build-tools = $BT_NAME / platform $PLATFORM"
echo "JDK         = $JDK"

# ---------- Shizuku 依赖 ----------
BUILD="$ROOT/build"
LIBS="$BUILD/libs"
mkdir -p "$LIBS" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"
API_AAR="$LIBS/api-13.1.5.aar"
PROVIDER_AAR="$LIBS/provider-13.1.5.aar"
AIDL_AAR="$LIBS/aidl-13.1.5.aar"
SHARED_AAR="$LIBS/shared-13.1.5.aar"
BASE_URL="https://repo1.maven.org/maven2/dev/rikka/shizuku"
if [ ! -f "$API_AAR" ]; then
  echo "下载 Shizuku api AAR ..."
  curl -fsSL -o "$API_AAR" "$BASE_URL/api/13.1.5/api-13.1.5.aar"
fi
if [ ! -f "$PROVIDER_AAR" ]; then
  echo "下载 Shizuku provider AAR ..."
  curl -fsSL -o "$PROVIDER_AAR" "$BASE_URL/provider/13.1.5/provider-13.1.5.aar"
fi
if [ ! -f "$AIDL_AAR" ]; then
  echo "下载 Shizuku aidl AAR ..."
  curl -fsSL -o "$AIDL_AAR" "$BASE_URL/aidl/13.1.5/aidl-13.1.5.aar"
fi
if [ ! -f "$SHARED_AAR" ]; then
  echo "下载 Shizuku shared AAR ..."
  curl -fsSL -o "$SHARED_AAR" "$BASE_URL/shared/13.1.5/shared-13.1.5.aar"
fi
mkdir -p "$BUILD/libs/api" "$BUILD/libs/provider" "$BUILD/libs/aidl" "$BUILD/libs/shared"
unzip -o -q "$API_AAR" classes.jar -d "$BUILD/libs/api"
unzip -o -q "$PROVIDER_AAR" classes.jar -d "$BUILD/libs/provider"
unzip -o -q "$AIDL_AAR" classes.jar -d "$BUILD/libs/aidl"
unzip -o -q "$SHARED_AAR" classes.jar -d "$BUILD/libs/shared"
CP_SEP=":"
[ -n "${WINDIR:-}" ] && CP_SEP=";"
API_JAR="$BUILD/libs/api/classes.jar"
PROVIDER_JAR="$BUILD/libs/provider/classes.jar"
AIDL_JAR="$BUILD/libs/aidl/classes.jar"
SHARED_JAR="$BUILD/libs/shared/classes.jar"
DEPS="$API_JAR$CP_SEP$PROVIDER_JAR$CP_SEP$AIDL_JAR$CP_SEP$SHARED_JAR"

# ---------- 1. aapt2 编译资源 ----------
if [ "$FLAVOR" = "hongguo" ]; then
  echo "flavor      = hongguo (红果短剧专用版)"
  RES_SRC="$BUILD/res_src"
  rm -rf "$RES_SRC"
  mkdir -p "$RES_SRC"
  cp -r "$ROOT/app/src/main/res/." "$RES_SRC/"
  cp -r "$ROOT/flavors/hongguo/res/." "$RES_SRC/"
  MANIFEST="$ROOT/flavors/hongguo/AndroidManifest.xml"
  EXTRA_LINK="--custom-package com.ariospe.wheelskip"
  OUT_DIR="$ROOT/app/build/outputs/apk/hongguo"
  OUT_NAME="WheelSkip-Hongguo-debug.apk"
else
  RES_SRC="$ROOT/app/src/main/res"
  MANIFEST="$ROOT/app/src/main/AndroidManifest.xml"
  EXTRA_LINK=""
  OUT_DIR="$ROOT/app/build/outputs/apk/debug"
  OUT_NAME="WheelSkip-debug.apk"
fi
rm -f "$BUILD/res.zip" "$BUILD/base.apk" "$BUILD/aligned.apk"
rm -rf "$BUILD/dex"
mkdir -p "$BUILD/dex"
"$AAPT2" compile --dir "$RES_SRC" -o "$BUILD/res.zip"

# ---------- 2. aapt2 链接资源 + 清单，生成 R.java ----------
rm -rf "$BUILD/gen"
mkdir -p "$BUILD/gen"
"$AAPT2" link -o "$BUILD/base.apk" \
  -I "$PLATFORM_JAR" \
  --manifest "$MANIFEST" \
  -R "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  $EXTRA_LINK \
  --min-sdk-version 26 --target-sdk-version 33 \
  --version-code 9 --version-name 1.5.1 \
  --auto-add-overlay

# ---------- 3. javac ----------
find "$ROOT/app/src/main/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
rm -rf "$BUILD/classes"
mkdir -p "$BUILD/classes"
CP_SEP=":"
[ -n "${WINDIR:-}" ] && CP_SEP=";"
"$JAVAC" -source 8 -target 8 -encoding UTF-8 -nowarn -Xlint:-options \
  -bootclasspath "$PLATFORM_JAR" \
  -classpath "$DEPS" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

# ---------- 4. d8 -> classes.dex ----------
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$JAVA" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
  --release --min-api 26 --lib "$PLATFORM_JAR" \
  --output "$BUILD/dex" \
  @"$BUILD/classes.txt" "$API_JAR" "$PROVIDER_JAR" "$AIDL_JAR" "$SHARED_JAR"

# ---------- 5. 把 classes.dex 塞进 APK ----------
(cd "$BUILD/dex" && "$JAR" uf "$BUILD/base.apk" classes.dex)

# ---------- 6. zipalign ----------
"$ZIPALIGN" -f 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

# ---------- 7. 签名 ----------
KS="$BUILD/debug.keystore"
if [ ! -f "$KS" ]; then
  "$KEYTOOL" -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
mkdir -p "$OUT_DIR"
OUT="$OUT_DIR/$OUT_NAME"
"$JAVA" -jar "$BT/lib/apksigner.jar" sign \
  --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey \
  --out "$OUT" "$BUILD/aligned.apk"

"$JAVA" -jar "$BT/lib/apksigner.jar" verify --print-certs "$OUT" | head -5
echo "OK -> $OUT"
