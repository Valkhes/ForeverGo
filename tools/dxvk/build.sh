#!/usr/bin/env bash
# Builds dxvk-2.4.1-wow-aarch64-powervr1.wcp: DXVK v2.4.1 with powervr-bgra8-memcap.patch, for plain Windows ARM64.
# Usage: tools/dxvk/build.sh [output directory]. Needs Docker; everything else is installed in the container.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
OUT="${1:-$SCRIPT_DIR/../../app/src/main/assets/bundled_components}"
mkdir -p "$OUT"
OUT="$(cd "$OUT" && pwd)"

# amd64, because the pinned llvm-mingw (the same one release.yml uses) is an x86_64 build.
docker run --rm -i --platform linux/amd64 -v "$SCRIPT_DIR:/patches:ro" -v "$OUT:/out" \
    ubuntu@sha256:168a88cc61bdd95c8f871e3903d4e0a525e340c2b28a70dadd6d1503ecc7c391 bash -s <<'CONTAINER'
set -euo pipefail
VERSION=2.4.1-wow-aarch64-powervr1
DXVK_TAG=v2.4.1
DXVK_COMMIT=0cf05780abd7250c2cd713b7749cf32180157cf5
LLVM_MINGW=llvm-mingw-20261104-ucrt-ubuntu-22.04-x86_64
LLVM_MINGW_SHA256=919380403de87dca3c581c2053230cd298af5e891286628ba0613b7fed370926

export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -qq -y --no-install-recommends ca-certificates curl git glslang-tools meson ninja-build xz-utils zstd >/dev/null

mkdir /build && cd /build
curl -fsSL -o mingw.tar.xz "https://github.com/mstorsjo/llvm-mingw/releases/download/20261104/$LLVM_MINGW.tar.xz"
echo "$LLVM_MINGW_SHA256  mingw.tar.xz" | sha256sum -c -
tar -xJf mingw.tar.xz
export PATH="/build/$LLVM_MINGW/bin:$PATH"

git -c advice.detachedHead=false clone -q --depth 1 --branch "$DXVK_TAG" --recurse-submodules --shallow-submodules \
    https://github.com/doitsujin/dxvk.git dxvk
[ "$(git -C dxvk rev-parse HEAD)" = "$DXVK_COMMIT" ] || { echo "$DXVK_TAG is not $DXVK_COMMIT" >&2; exit 1; }
# The first one only makes DXVK 2.4.1 compile with this toolchain's libc++.
git -C dxvk apply /patches/llvm-23-build.patch /patches/powervr-bgra8-memcap.patch

cat > cross.txt <<'CROSS'
[binaries]
c = 'aarch64-w64-mingw32-clang'
cpp = 'aarch64-w64-mingw32-clang++'
ar = 'llvm-ar'
strip = 'aarch64-w64-mingw32-strip'
windres = 'aarch64-w64-mingw32-windres'

[properties]
needs_exe_wrapper = true

[host_machine]
system = 'windows'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'
CROSS
# No timestamp, so the same sources give the same DLLs.
meson setup obj dxvk --cross-file cross.txt --buildtype release \
    -Denable_d3d8=false -Denable_d3d9=false -Denable_d3d10=false \
    -Dc_link_args=-Wl,--no-insert-timestamp -Dcpp_link_args=-Wl,--no-insert-timestamp
ninja -C obj src/d3d11/d3d11.dll src/dxgi/dxgi.dll

mkdir -p wcp/system32 wcp/licenses
for dll in d3d11 dxgi; do
    aarch64-w64-mingw32-strip -s -o "wcp/system32/$dll.dll" "obj/src/$dll/$dll.dll"
done
cp "$LLVM_MINGW"/aarch64-w64-mingw32/share/mingw32/COPYING* wcp/licenses/
cp "$LLVM_MINGW/LICENSE.TXT" wcp/licenses/LLVM.txt
cp dxvk/LICENSE wcp/licenses/DXVK.txt
cp dxvk/subprojects/libdisplay-info/LICENSE wcp/licenses/libdisplay-info.txt
cat > wcp/profile.json <<PROFILE
{
  "type": "DXVK",
  "versionName": "$VERSION",
  "versionCode": 1,
  "description": "DXVK 2.4.1 for Windows ARM64, patched for PowerVR GPUs.",
  "files": [
    {
      "source": "system32/dxgi.dll",
      "target": "\${system32}/dxgi.dll"
    },
    {
      "source": "system32/d3d11.dll",
      "target": "\${system32}/d3d11.dll"
    }
  ]
}
PROFILE
chmod -R u=rwX,go=rX wcp
chmod 755 wcp/system32/*.dll
# profile.json goes last: the app takes its presence as proof that the DLLs were unpacked.
tar --sort=name --mtime=@0 --owner=0 --group=0 --numeric-owner -C wcp -cf - licenses system32 profile.json |
    zstd -q -19 -f -o "/out/dxvk-$VERSION.wcp"
sha256sum "/out/dxvk-$VERSION.wcp"
CONTAINER
