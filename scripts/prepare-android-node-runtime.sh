#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

RELEASE_URL="${NODEJS_MOBILE_URL:-https://github.com/nodejs-mobile/nodejs-mobile/releases/download/v18.20.4/nodejs-mobile-v18.20.4-android.zip}"
CACHE_DIR=".cache"
ZIP="$CACHE_DIR/nodejs-mobile-v18.20.4-android.zip"
JNI_DIR="android/app/src/main/jniLibs/arm64-v8a"
INCLUDE_DIR="android/app/libnode/include"

if [ ! -f "$ZIP" ]; then
  mkdir -p "$CACHE_DIR"
  echo "下载 nodejs-mobile v18.20.4 Android 运行时…"
  curl -L --fail --retry 3 -o "$ZIP" "$RELEASE_URL"
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT
unzip -q "$ZIP" 'bin/arm64-v8a/libnode.so' 'include/node/*' -d "$TMP_DIR"

mkdir -p "$JNI_DIR" "$INCLUDE_DIR"
cp "$TMP_DIR/bin/arm64-v8a/libnode.so" "$JNI_DIR/libnode.so"
rm -rf "$INCLUDE_DIR/node"
cp -R "$TMP_DIR/include/node" "$INCLUDE_DIR/node"

# 仅移除调试信息，保留 node::Start 等导出符号。
if [ -x "${ANDROID_HOME:-}/ndk/24.0.8215888/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" ]; then
  "${ANDROID_HOME}/ndk/24.0.8215888/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-debug "$JNI_DIR/libnode.so" || true
fi

echo "nodejs-mobile runtime ready: $JNI_DIR/libnode.so"
echo "Node headers ready: $INCLUDE_DIR/node"
