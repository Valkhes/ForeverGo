#!/usr/bin/env bash
# Host tests of the frame generation math that needs no phone.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
for test in "$ROOT"/app/src/test/cpp/framegen_*_test.cpp; do
    c++ -std=c++17 -O1 -g -Wall -Wextra -Werror -fsanitize=address,undefined -I "$ROOT/app/src/main/cpp/framegen" "$test" -o "$OUT/test"
    "$OUT/test"
done
