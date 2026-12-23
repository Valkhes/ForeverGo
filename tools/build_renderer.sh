#!/usr/bin/env bash
# Builds libvulkan_renderer.so and libextras.so from app/src/main/cpp and puts them where the app packs them.
# The app build itself doesn't compile native code, so run this and commit the libraries after every change.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
NDK="${ANDROID_NDK:-$SDK/ndk/27.1.12297006}"
CMAKE="$SDK/cmake/3.22.1/bin"
OUT="${BUILD_DIR:-$ROOT/app/build/renderer}"

"$ROOT/tools/fetch_renderer_sources.sh"
"$CMAKE/cmake" -S "$ROOT/app/src/main/cpp" -B "$OUT" -G Ninja -DCMAKE_MAKE_PROGRAM="$CMAKE/ninja" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
    -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DFG_RENDERER_ONLY=ON
"$CMAKE/ninja" -C "$OUT" vulkan_renderer
install -m 644 "$(find "$OUT" -name libvulkan_renderer.so | head -1)" "$ROOT/app/src/modern/jniLibs/arm64-v8a/libvulkan_renderer.so"

"$CMAKE/cmake" -S "$ROOT/app/src/main/cpp/extras" -B "$OUT/extras" -G Ninja -DCMAKE_MAKE_PROGRAM="$CMAKE/ninja" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
    -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release
"$CMAKE/ninja" -C "$OUT/extras" extras
install -m 644 "$(find "$OUT/extras" -name libextras.so | head -1)" "$ROOT/app/src/modern/jniLibs/arm64-v8a/libextras.so"
