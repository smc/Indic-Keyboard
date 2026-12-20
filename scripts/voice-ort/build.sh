#!/usr/bin/env bash
# Run on Linux with an isolated Python environment and a clean ORT checkout.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
src=$(cd "${1:?Pass the path to the Microsoft ONNX Runtime v1.24.1 checkout}" && pwd)
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
ndk="$ANDROID_HOME/ndk/29.0.14206865"
work="$here/../../java/.gradle/voice-ort"
config="$here/operators.config"
rev=470ae16099a74fe05e31f2530489332c0525edb5
cd "$src"
if [[ $(git rev-parse HEAD) != "$rev" || -n $(git status --porcelain --untracked-files=normal) ]]; then
    echo "Expected a clean Microsoft ONNX Runtime v1.24.1 checkout ($rev)" >&2
    exit 1
fi
# Keep different operator configurations out of each other's CMake caches.
key=$(sha256sum "$config" | cut -d' ' -f1)
out="$work/$key"
mkdir -p "$out"
./build.sh --config Release --enable_lto --android --android_abi arm64-v8a --android_api 24 \
    --android_sdk_path "$ANDROID_HOME" --android_ndk_path "$ndk" \
    --build_shared_lib --targets onnxruntime --skip_tests --parallel "${JOBS:-6}" \
    --include_ops_by_config "$config" --skip_submodule_sync --cmake_generator Ninja \
    --build_dir "$(realpath "$out/build")" --disable_ml_ops --cmake_extra_defines \
    CMAKE_POLICY_VERSION_MINIMUM=3.5 CMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384
tools="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
lib="$out/libonnxruntime.so"
"$tools/llvm-strip" --strip-unneeded "$out/build/Release/libonnxruntime.so" -o "$lib.tmp"
"$tools/llvm-readelf" --dyn-syms --wide "$lib.tmp" > "$out/symbols.txt"
for api in OrtGetApiBase OrtSessionOptionsAppendExecutionProvider_CPU; do
    grep -Fq "$api@@VERS_1.24.1" "$out/symbols.txt"
done
mv "$lib.tmp" "$lib"
sha256sum "$lib"
