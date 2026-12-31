#!/usr/bin/env bash
cd "$(dirname "$0")"

PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"
R8_JAR="${R8_JAR:-$HOME/r8/r8.jar}"

if [ -z "${KEYSTORE:-}" ] && [ -f signing/debug.jks ]; then
  KEYSTORE="$(pwd)/signing/debug.jks"
else
  KEYSTORE="${KEYSTORE:-$HOME/.android/debug.keystore}"
fi
TOOLS="${TOOLS:-}"
OUT="build"
APP="app"

if [ ! -f "$R8_JAR" ]; then
  echo "ERROR: 找不到 R8 jar: $R8_JAR" >&2
  exit 1
fi

jar_ok() {
  local f="$1" list
  [ -f "$f" ] || return 1
  list="$(jar tf "$f" 2>/dev/null)" || return 1
  case "$list" in
    *"android/R\$style.class"*) ;;
    *) return 1 ;;
  esac
  case "$list" in
    *resources.arsc*) ;;
    *) return 1 ;;
  esac
  if command -v unzip >/dev/null 2>&1; then
    unzip -p "$f" resources.arsc 2>/dev/null | grep -c "Theme.Material" >/dev/null || return 1
    unzip -p "$f" 'android/Manifest$permission.class' 2>/dev/null \
      | grep -c "POST_NOTIFICATIONS" >/dev/null || return 1
  fi
  return 0
}

candidates=()
if [ -n "${ANDROID_JAR:-}" ]; then candidates+=("$ANDROID_JAR"); fi
candidates+=(
  "$PREFIX/share/java/android.jar"
  "$HOME/android-34.jar"
  "$HOME/android-33.jar"
  "$HOME/android-35.jar"
  "$HOME/android.jar"
)
for base in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$PREFIX/opt/android-sdk" "$HOME/Android/Sdk"; do
  [ -n "$base" ] || continue
  while IFS= read -r f; do
    [ -n "$f" ] && candidates+=("$f")
  done < <(ls -1d "$base"/platforms/android-*/android.jar 2>/dev/null | sort -rV)
done

ANDROID_JAR=""
for f in "${candidates[@]+"${candidates[@]}"}"; do
  if jar_ok "$f"; then ANDROID_JAR="$f"; break; fi
done
if [ -z "$ANDROID_JAR" ]; then
  echo "ERROR: 没有可用的 android.jar" >&2
  exit 1
fi

MIN_SDK="${MIN_SDK:-21}"
if [ -z "${TARGET_SDK:-}" ]; then
  auto="$(printf '%s' "$ANDROID_JAR" | grep -oE 'android-[0-9]+' | head -1 | cut -d- -f2)"
  TARGET_SDK="${auto:-34}"
fi

pick() {
  name="$1"
  val="${2:-}"
  if [ -n "$val" ]; then
    echo "$val"
  elif [ -n "$TOOLS" ] && [ -x "$TOOLS/$name" ]; then
    echo "$TOOLS/$name"
  elif command -v "$name" >/dev/null 2>&1; then
    command -v "$name"
  else
    echo ""
  fi
}

AAPT2="$(pick aapt2 "${AAPT2:-}")"
ZIPALIGN="$(pick zipalign "${ZIPALIGN:-}")"
APKSIGNER="$(pick apksigner "${APKSIGNER:-}")"

for t in "$AAPT2" "$ZIPALIGN" "$APKSIGNER"; do
  if [ -z "$t" ]; then
    echo "缺少构建工具" >&2
    exit 1
  fi
done

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

VERSION_CODE="$(grep -o 'android:versionCode="[0-9]*"' AndroidManifest.xml | head -1 | tr -dc '0-9')"
VERSION_NAME="$(grep -o 'android:versionName="[^"]*"' AndroidManifest.xml | head -1 | sed 's/.*="//; s/"$//')"
[ -z "$VERSION_CODE" ] && VERSION_CODE=1

echo "[1/8] aapt2 compile"
"$AAPT2" compile --dir res -o "$OUT/res.zip"

echo "[2/8] aapt2 link"
"$AAPT2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
  --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --java "$OUT/gen" -o "$OUT/unsigned.apk" "$OUT/res.zip"

echo "[3/8] javac"
javac -source 8 -target 8 -nowarn -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')

echo "[4/8] r8"
CLASS_FILES="$(find "$OUT/classes" -name '*.class')"

cat > "$OUT/r8-rules.pro" <<'EOF'
-keep public class * extends android.app.Activity { public <init>(); }
-keep public class * extends android.app.Application { public <init>(); }
-keep public class * extends android.app.Service { public <init>(); }
-keep public class * extends android.content.ContentProvider { public <init>(); }
-keep public class * extends android.content.BroadcastReceiver { public <init>(); }
-keepclassmembers class **.R$* { public static <fields>; }
-keepclasseswithmembernames class * { native <methods>; }
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-dontoptimize
EOF

java -cp "$R8_JAR" com.android.tools.r8.R8 \
  --release \
  --min-api "$MIN_SDK" \
  --lib "$ANDROID_JAR" \
  --pg-conf "$OUT/r8-rules.pro" \
  --output "$OUT/dex" \
  $CLASS_FILES


echo "[5/8] C 源码编译"
JNI_INC="${JNI_INC:-}"
if [ -z "$JNI_INC" ]; then
  JNI_H="$(find "$PREFIX/lib/jvm" -name jni.h 2>/dev/null | head -1 || true)"
  if [ -n "$JNI_H" ]; then JNI_INC="$(dirname "$JNI_H")"; fi
fi
CC_BIN="${CC:-}"
if [ -z "$CC_BIN" ]; then
  CC_BIN="$(command -v clang || true)"
  if [ -z "$CC_BIN" ]; then CC_BIN="$(command -v gcc || true)"; fi
fi
if [ -n "$CC_BIN" ] && [ -n "$JNI_INC" ] && [ "${SKIP_NATIVE:-0}" != "1" ]; then
  ABI="${ABI:-}"
  if [ -z "$ABI" ]; then
    case "$(uname -m)" in
      aarch64|arm64) ABI=arm64-v8a ;;
      armv7l|armv8l) ABI=armeabi-v7a ;;
      x86_64|amd64) ABI=x86_64 ;;
      i686|i386) ABI=x86 ;;
      *) ABI=arm64-v8a ;;
    esac
  fi
  mkdir -p "$OUT/lib/$ABI"
  JNI_MD=""
  if [ -d "$JNI_INC/linux" ]; then JNI_MD="-I$JNI_INC/linux"; fi
  if [ -d "$JNI_INC/darwin" ]; then JNI_MD="-I$JNI_INC/darwin"; fi
  if "$CC_BIN" -shared -fPIC -O2 -s -o "$OUT/lib/$ABI/libjmcore.so" jni/jm_core.c \
    -I"$JNI_INC" $JNI_MD ${JNI_INC_EXTRA:-}; then
    echo "       native -> $OUT/lib/$ABI/libjmcore.so"
  else
    echo "       native 编译失败"
    rm -rf "$OUT/lib"
  fi
else
  echo "       skip native"
fi

echo "[6/8] 注入 dex 与原生库"
if command -v zip >/dev/null 2>&1; then
  (cd "$OUT/dex" && zip -q -X ../unsigned.apk classes.dex)
  if [ -d "$OUT/lib" ]; then
    (cd "$OUT" && zip -q -X -0 -r unsigned.apk lib)
  fi
else
  (cd "$OUT/dex" && jar uf ../unsigned.apk classes.dex)
  if [ -d "$OUT/lib" ]; then
    (cd "$OUT" && for f in $(find lib -name '*.so'); do jar uf unsigned.apk "$f"; done)
  fi
fi

echo "[7/8] zipalign"
"$ZIPALIGN" -p -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "[8/8] apksigner"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" \
    -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi
"$APKSIGNER" sign --ks "$KEYSTORE" \
  --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/$APP.apk" "$OUT/aligned.apk"
"$APKSIGNER" verify "$OUT/$APP.apk"

echo "构建完成: $OUT/$APP.apk"
ls -lh "$OUT/$APP.apk"
