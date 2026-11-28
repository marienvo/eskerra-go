#!/usr/bin/env bash
set -euo pipefail

source_dir="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$source_dir/../../.." && pwd)"
notebox="$(realpath "${1:-$repo/../notebox}")"
ndk="$(realpath "${2:?Pass the Android NDK directory as the second argument}")"
build_dir="$repo/build/search-parity/native"
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
clang="$toolchain/x86_64-linux-android26-clang"
target=x86_64-linux-android
mkdir -p "$build_dir"
python3 - "$notebox" "$build_dir" <<'PY'
import json
import shutil
import sys
from pathlib import Path

notebox, output = map(Path, sys.argv[1:])
shutil.copyfile(notebox / "Cargo.lock", output / "Cargo.lock")
crate = json.dumps(str(notebox / "crates/eskerra-vault-search"))
(output / "Cargo.toml").write_text(f"""
[package]
name = "search-parity-probe"
version = "0.0.0"
edition = "2021"

[lib]
path = "lib.rs"
crate-type = ["staticlib"]

[dependencies]
eskerra-vault-search = {{ path = {crate} }}
serde_json = "1"

[profile.release]
panic = "abort"
""")
PY
cp "$source_dir/native/lib.rs" "$build_dir/lib.rs"

export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$clang"
export CC_x86_64_linux_android="$clang"
export AR_x86_64_linux_android="$toolchain/llvm-ar"
cargo build --offline --release --manifest-path "$build_dir/Cargo.toml" --target "$target"
"$clang" -O2 -Wall -Wextra -shared "$source_dir/native/jni.c" \
    "$build_dir/target/$target/release/libsearch_parity_probe.a" \
    -Wl,--gc-sections -Wl,--exclude-libs,ALL -ldl -llog -lm \
    -o "$build_dir/libsearch_parity.so"
"$toolchain/llvm-strip" --strip-unneeded "$build_dir/libsearch_parity.so"
echo "$build_dir/libsearch_parity.so"
