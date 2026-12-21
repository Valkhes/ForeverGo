#!/usr/bin/env bash
set -euo pipefail

REPO_DIR="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$REPO_DIR/app/src/main/assets/bundled_components"
RELEASE_URL="${COMPONENTS_URL:-https://github.com/jaredgei/wow-forever-android/releases/download/components-v1}"
DRIVERS_URL="${DRIVERS_URL:-https://github.com/racha/ForeverGo/releases/download/components-v2}"
PROTON_URL="${PROTON_URL:-https://github.com/GameNative/proton-wine/releases/download/proton-11.0-3-20261221}"
FILES=(
    proton-11.0-3-arm64ec.wcp
    dxvk-2.4.1-wow-aarch64-test.wcp
    dxvk-2.4.1-wow-aarch64-vkcache1.wcp
    dxvk-2.6.2-wow-aarch64-powervr2.wcp
    turnip-wow-26.3.zip
    turnip-gen8-kgsl.zip
    turnip-gen8-fgfix.zip
    mali-panvk-27.0.0-devel-r10.zip
    wrapper.tzst
    wrapper-gamenative-20261212.tzst
)

mkdir -p "$DEST"
for f in "${FILES[@]}"; do
    if [ -s "$DEST/$f" ]; then
        echo "have $f"
    elif [ -n "${1:-}" ] && [ -s "$1/$f" ]; then
        cp "$1/$f" "$DEST/$f"
        echo "copied $f"
    else
        if [[ "$f" == wrapper*.tzst ]]; then
            curl -fL --retry 3 -o "$DEST/$f.part" "https://downloads.gamenative.app/graphics_driver/$f"
        elif [[ "$f" == proton-11.0-3-* ]]; then
            curl -fL --retry 3 -o "$DEST/$f.part" "$PROTON_URL/$f"
        elif [[ "$f" == mali-panvk-* ]]; then
            curl -fL --retry 3 -o "$DEST/$f.part" "https://github.com/JimVulkan/mali-panvk/releases/download/v1.6.0/$f"
        elif [[ "$f" == turnip-* || "$f" == dxvk-*-vkcache*.wcp || "$f" == dxvk-*-powervr*.wcp ]]; then
            # ForeverGo's own patched builds live on the components-v2 pre-release, not upstream's.
            curl -fL --retry 3 -o "$DEST/$f.part" "$DRIVERS_URL/$f"
        else
            curl -fL --retry 3 -o "$DEST/$f.part" "$RELEASE_URL/$f"
        fi
        mv "$DEST/$f.part" "$DEST/$f"
        echo "downloaded $f"
    fi
done

(cd "$DEST" && shasum -a 256 -c "$REPO_DIR/tools/components.sha256")
