#!/usr/bin/env bash
set -euo pipefail

ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_HOME:-$HOME/Android/Sdk}/ndk/26.3.11579264}"
ANDROID_API="${ANDROID_API:-26}"
BUILD_TYPE="${BUILD_TYPE:-Release}"
ABIS=("arm64-v8a")

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(dirname "$SCRIPT_DIR")"
NATIVE_DIR="$ROOT_DIR/native"
JNILIBS_DIR="$ROOT_DIR/app/src/main/jniLibs"

if [ ! -d "$ANDROID_NDK_HOME" ]; then
  echo "Error: ANDROID_NDK_HOME tidak ditemukan di: $ANDROID_NDK_HOME"
  exit 1
fi

TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake"
CPU_COUNT="$(nproc 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 4)"

for ABI in "${ABIS[@]}"; do
  echo "==> Membangun library native untuk ABI: $ABI ($BUILD_TYPE)"
  BUILD_DIR="$NATIVE_DIR/build/$ABI"
  mkdir -p "$BUILD_DIR" "$JNILIBS_DIR/$ABI"

  cmake -S "$NATIVE_DIR" -B "$BUILD_DIR" \
    -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN_FILE" \
    -DANDROID_ABI="$ABI" \
    -DANDROID_PLATFORM="android-${ANDROID_API}" \
    -DCMAKE_BUILD_TYPE="$BUILD_TYPE" \
    -DANDROID_STL=c++_shared

  cmake --build "$BUILD_DIR" --parallel "$CPU_COUNT"
  cp -f "$BUILD_DIR/libgame_runner.so" "$JNILIBS_DIR/$ABI/"
  echo "==> Selesai: $JNILIBS_DIR/$ABI/libgame_runner.so"
done
