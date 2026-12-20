#!/usr/bin/env bash
# Sources tools/build_renderer.sh needs that this repo does not track. Pinned to the
# commits upstream GameNative records as submodule gitlinks, checked out into the paths CMakeLists.txt expects
# (both ignored by git). Nothing here falls back to another revision, and nothing existing is ever deleted: a folder
# that is not a clean checkout of its pin fails the run and is left for you to move.
set -euo pipefail

CPP="${FETCH_ROOT:-$(cd "$(dirname "$0")/.." && pwd)/app/src/main/cpp}"

# path | url | commit. A nested path comes after its parent, whose checkout leaves it as an empty submodule folder.
PINS=(
    "extras/adrenotools|https://github.com/Pipetto-crypto/libadrenotools.git|8483dfdaa2abf97ee89ad0e5f337e7b508550c6b"
    "extras/adrenotools/lib/linkernsbypass|https://github.com/Pipetto-crypto/liblinkernsbypass.git|b10d48548d608dfca38ffc449d0350335b2f3737"
    "lsfg-vk-android/thirdparty/dxbc|https://github.com/GameNative/dxbc.git|78ab59a8aaeb43cd1b0a5e91ba86722433a10b78"
)

die() { echo "$1" >&2; exit 1; }

for pin in "${PINS[@]}"; do
    IFS='|' read -r path url commit <<< "$pin"
    dir="$CPP/$path"
    # Only a .git of its own counts: git in an empty folder would answer for the repository around it.
    if [ -e "$dir/.git" ]; then
        head="$(git -C "$dir" rev-parse HEAD 2>/dev/null || true)"
        [ "$head" = "$commit" ] || die "$path: at ${head:-no commit}, expected $commit; move it away and run again"
        [ -z "$(git -C "$dir" status --porcelain --ignore-submodules=all)" ] || die "$path: has local changes; move it away and run again"
        echo "have $path $commit"
        continue
    fi
    [ ! -e "$dir" ] || { [ -d "$dir" ] && [ -z "$(ls -A "$dir")" ]; } || die "$path: exists but is no git checkout; move it away and run again"
    # Fetched elsewhere and moved in whole, so a failed fetch leaves nothing that looks finished.
    tmp="$(mktemp -d "${TMPDIR:-/tmp}/renderer-src.XXXXXX")"
    git -C "$tmp" init -q
    git -C "$tmp" fetch -q --depth 1 "$url" "$commit"
    git -C "$tmp" checkout -q --detach FETCH_HEAD
    [ "$(git -C "$tmp" rev-parse HEAD)" = "$commit" ] || die "$path: fetched something other than $commit"
    mkdir -p "$(dirname "$dir")"
    if [ -d "$dir" ]; then rmdir "$dir"; fi
    mv "$tmp" "$dir"
    echo "fetched $path $commit"
done
