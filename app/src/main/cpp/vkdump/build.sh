#!/bin/sh
# Builds the committed libvkdump.so, a program under a library's name so Android installs it. Usage: build.sh <NDK folder>
set -eu
dir=$(cd "$(dirname "$0")" && pwd)
"$1"/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android29-clang -fPIE -pie -O2 -Wall -Wextra \
    -Wl,-z,max-page-size=16384 -s -o "$dir/../../jniLibs/arm64-v8a/libvkdump.so" "$dir/vkdump.c" -ldl
