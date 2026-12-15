#!/usr/bin/env bash
# 构建并签名 Cici APK（无需 Gradle：aapt2 + javac + d8 + zipalign + apksigner）
set -e
ROOT=$(cd "$(dirname "$0")" && pwd)
BT="${BT:-/home/user/cici_build/tools/bt/android-14}"
JAVAC="${JAVAC:-/home/user/cici_build/tools/jdk/bin/javac}"
PLATFORM="${PLATFORM:-/home/user/cici_build/tools/pf/android-34-ext12/android.jar}"
APP="$ROOT/app"
OUT="$ROOT/build"
KS="$ROOT/cici-release.keystore"
KS_PASS="cici2026"
VER="1.0.1"

rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen" "$ROOT/dist"
cd "$APP"

# 注入 Pollinations 密钥（$POLL_KEY 优先，其次 .pollkey 文件）；不写入仓库
KEY="${POLL_KEY:-}"
if [ -z "$KEY" ] && [ -f "$ROOT/.pollkey" ]; then KEY=$(tr -d '\r\n' < "$ROOT/.pollkey"); fi
cat > "$APP/src/com/cici/app/BuildKey.java" <<EOF
package com.cici.app;
public final class BuildKey { public static final String POLL_KEY = "$KEY"; }
EOF
echo "[1/5] 编译资源"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"

echo "[2/5] 链接资源与清单"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLATFORM" \
  --manifest AndroidManifest.xml -A assets --java "$OUT/gen" \
  --min-sdk-version 21 --target-sdk-version 34 "$OUT/res.zip"

echo "[3/5] 编译 Java"
"$JAVAC" -source 8 -target 8 -encoding UTF-8 -bootclasspath "$PLATFORM" -classpath "$PLATFORM" \
  -d "$OUT/classes" $(find src -name '*.java')

echo "[4/5] dex + 打包"
"$BT/d8" --release --lib "$PLATFORM" --min-api 21 --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
cp "$OUT/base.apk" "$OUT/unsigned.apk"
cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex
cd "$OUT"
"$BT/zipalign" -f -p 4 unsigned.apk aligned.apk

echo "[5/5] 签名"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias cici -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Cici, OU=Mobile, O=Cici, L=Zhengzhou, ST=Henan, C=CN"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --min-sdk-version 21 --out "$ROOT/dist/Cici-v$VER.apk" aligned.apk
"$BT/apksigner" verify --print-certs "$ROOT/dist/Cici-v$VER.apk"
ls -lh "$ROOT/dist/Cici-v$VER.apk"
