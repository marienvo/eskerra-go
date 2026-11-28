#!/usr/bin/env bash
set -euo pipefail

source_dir="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$source_dir/../../.." && pwd)"
notebox="$(realpath "${1:-$repo/../notebox}")"
ndk="$(realpath "${2:?Pass the Android NDK directory as the second argument}")"
abi="${3:-x86_64}"
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
case "$abi" in
    x86_64) target=x86_64-linux-android ;;
    arm64-v8a) target=aarch64-linux-android ;;
    *) echo "Unsupported probe ABI: $abi" >&2; exit 1 ;;
esac
build_dir="$repo/build/search-parity/native/$abi"
clang="$toolchain/${target}26-clang"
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

target_env="${target//-/_}"
export "CARGO_TARGET_${target_env^^}_LINKER=$clang"
export "CC_$target_env=$clang"
export "AR_$target_env=$toolchain/llvm-ar"
cargo build --offline --release --manifest-path "$build_dir/Cargo.toml" --target "$target"
"$clang" -O2 -Wall -Wextra -shared "$source_dir/native/jni.c" \
    "$build_dir/target/$target/release/libsearch_parity_probe.a" \
    -Wl,--gc-sections -Wl,--exclude-libs,ALL -ldl -llog -lm \
    -o "$build_dir/libsearch_parity.so"
"$toolchain/llvm-strip" --strip-unneeded "$build_dir/libsearch_parity.so"
echo "$build_dir/libsearch_parity.so"
