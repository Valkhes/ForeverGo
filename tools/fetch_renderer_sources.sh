#!/usr/bin/env bash
# Sources tools/build_renderer.sh needs that this repo does not track. Pinned to the
# commits upstream GameNative records as submodule gitlinks, checked out into the paths CMakeLists.txt expects
# (both ignored by git). Nothing here falls back to another revision, and nothing existing is ever deleted: a folder
# that is not a clean checkout of its pin fails the run and is left for you to move.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
CPP="${FETCH_ROOT:-$SCRIPT_DIR/../app/src/main/cpp}"

# path | url | commit | optional patch (relative to tools/). A nested path comes after its parent, whose checkout leaves it as an empty submodule folder.
PINS=(
    "extras/adrenotools|https://github.com/Pipetto-crypto/libadrenotools.git|8483dfdaa2abf97ee89ad0e5f337e7b508550c6b|"
    "extras/adrenotools/lib/linkernsbypass|https://github.com/Pipetto-crypto/liblinkernsbypass.git|b10d48548d608dfca38ffc449d0350335b2f3737|patches/linkernsbypass-bti-mprotect.patch"
    "lsfg-vk-android/thirdparty/dxbc|https://github.com/GameNative/dxbc.git|78ab59a8aaeb43cd1b0a5e91ba86722433a10b78|"
)

die() { echo "$1" >&2; exit 1; }

apply_patch_if_needed() {
    local dir="$1" patch="$2" path="$3"
    [ -n "$patch" ] || return 0
    local patch_file="$SCRIPT_DIR/$patch"
    [ -f "$patch_file" ] || die "$path: patch not found: $patch_file"
    if git -C "$dir" apply --reverse --check "$patch_file" 2>/dev/null; then
        return 0
    fi
    git -C "$dir" apply "$patch_file" || die "$path: failed to apply $patch"
    echo "patched $path ($patch)"
}

for pin in "${PINS[@]}"; do
    IFS='|' read -r path url commit patch <<< "$pin"
    dir="$CPP/$path"
    # Only a .git of its own counts: git in an empty folder would answer for the repository around it.
    if [ -e "$dir/.git" ]; then
        head="$(git -C "$dir" rev-parse HEAD 2>/dev/null || true)"
        [ "$head" = "$commit" ] || die "$path: at ${head:-no commit}, expected $commit; move it away and run again"
        if [ -n "$(git -C "$dir" status --porcelain --ignore-submodules=all)" ]; then
            if [ -n "$patch" ] && [ -z "$(git -C "$dir" ls-files --others --exclude-standard)" ] && \
               git -C "$dir" apply --reverse --check "$SCRIPT_DIR/$patch" 2>/dev/null && \
               diff -q <(git -C "$dir" diff --no-color | grep -E '^[+-][^+-]') <(grep -E '^[+-][^+-]' "$SCRIPT_DIR/$patch") >/dev/null 2>&1; then
                echo "have $path $commit (patched)"
                continue
            fi
            die "$path: has local changes; move it away and run again"
        fi
        apply_patch_if_needed "$dir" "$patch" "$path"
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
    apply_patch_if_needed "$tmp" "$patch" "$path"
    mkdir -p "$(dirname "$dir")"
    if [ -d "$dir" ]; then rmdir "$dir"; fi
    mv "$tmp" "$dir"
    echo "fetched $path $commit"
done
