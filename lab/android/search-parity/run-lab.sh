#!/usr/bin/env bash
set -euo pipefail

source_dir="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$source_dir/../../.." && pwd)"
engine="${1:?Pass fts5 or tantivy}"
runs="${2:-5}"
first_run="${3:-1}"
case "${4:-debug}" in
    debug) variant=debug; abi=x86_64; lab_flags=() ;;
    arm64-profile) variant=profile; abi=arm64-v8a; lab_flags=(--arm64-profile) ;;
    *) echo "Pass debug or arm64-profile as the fourth argument" >&2; exit 1 ;;
esac
artifacts="${ESKERRA_SEARCH_PARITY_OUTPUT:-$repo/lab/android/artifacts/search-parity-$variant}"
apk="$repo/app/build/outputs/apk/androidTest/$variant/app-$variant-androidTest.apk"
library="$repo/app/src/androidTest/jniLibs/$abi/libsearch_parity.so"
if [[ "$engine" != fts5 && "$engine" != tantivy ]]; then
    echo "Pass fts5 or tantivy" >&2
    exit 1
fi
if [[ -e "$library" ]]; then
    echo "An existing probe library was found at $library" >&2
    exit 1
fi
mkdir -p "$artifacts"
if [[ "$engine" == tantivy ]]; then
    mkdir -p "$(dirname "$library")"
    cp "$repo/build/search-parity/native/$abi/libsearch_parity.so" "$library"
    trap 'rm -f "$library"' EXIT
fi

for ((run = first_run; run < first_run + runs; run++)); do
    raw="$artifacts/$engine-$run.instrumentation"
    if ! "$repo/lab/android/lab" test "${lab_flags[@]}" --class "com.eskerra.go.data.search.VaultSearchParityProbe#$engine" > "$raw" 2>&1; then
        tail -60 "$raw" >&2
        exit 1
    fi
    python3 "$source_dir/capture.py" android "$raw" > "$artifacts/$engine-$run.json"
    stat -c%s "$apk" > "$artifacts/$engine-$run-apk-bytes.txt"
    echo "$engine run $run captured"
done
