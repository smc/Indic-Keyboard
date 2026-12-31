#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Requires stable Rust and rustup target add aarch64-linux-android thumbv7neon-linux-androideabi
set -euo pipefail
rev=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
out=$1
mkdir -p "$out"
cache="${TINYASR_REPO:-$HOME/.cache/indic-keyboard/tinyasr}"
if ! git -C "$cache" cat-file -e "$rev^{commit}" 2>/dev/null; then
    if [[ ${2:-} == offline || -n ${TINYASR_REPO:-} ]]; then
        echo "Missing pinned TinyASR source. Run an online build first or set TINYASR_REPO." >&2
        exit 1
    fi
    git init -q "$cache"
    git -C "$cache" remote add upstream https://github.com/dkaraush/tinyasr.git 2>/dev/null || true
    git -C "$cache" fetch --depth=1 --filter=blob:none upstream "$rev"
fi
# Extract only the reviewed, dependency-free library, never the model weights.
src=$(mktemp -d "$out/src.XXXXXXXX")
trap 'rm -rf "$src"' EXIT
export GIT_INDEX_FILE="$src/index"
if [[ ${2:-} == offline ]]; then export GIT_NO_LAZY_FETCH=1; fi
git -C "$cache" read-tree "$rev"
git -C "$cache" ls-tree -rz --name-only "$rev" Cargo.toml src include LICENSE |
    git -C "$cache" checkout-index --prefix="$src/" -z --stdin
unset GIT_INDEX_FILE
cp "$src/include/tinyasr.h" "$out/"
for pair in arm64-v8a:aarch64-linux-android armeabi-v7a:thumbv7neon-linux-androideabi; do
    abi=${pair%:*}
    target=${pair#*:}
    cargo build --offline --manifest-path "$src/Cargo.toml" --target-dir "$src/target" \
        --target "$target" --release --lib --features c-api
    mkdir -p "$out/$abi"
    cp "$src/target/$target/release/libtinyasr.a" "$out/$abi/"
done
