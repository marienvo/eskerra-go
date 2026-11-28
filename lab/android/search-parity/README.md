# Vault search parity probe

The [fixture](../../../app/src/androidTest/assets/search-parity.json) generates the same
245 synthetic files on desktop and Android. Its 17 queries cover fuzzy matching,
query syntax, accents, source line numbers, collation, the 200-result boundary,
and file eligibility. The 225 bulk notes put equal-relevance hits across the boundary.

The Android probe runs in the Lab's separate instrumentation app, with a new
app-private synthetic vault per run. The native library is staged into the test APK
for Tantivy runs and removed afterward. Both engines return the same JSON fields
through the harness. Each test emits its report through the instrumentation runner.

## Reproduce

Use a Linux x86-64 host, the Android Lab, the Android NDK, Rust with the
`x86_64-linux-android` and `aarch64-linux-android` targets, Python 3, and Node with TypeScript stripping (the
comparison imports Notebox's real result comparator). The native build uses the
Notebox lockfile and the local Cargo cache. Run these commands from the Eskerra Go root.

```bash
cargo build --manifest-path ../notebox/Cargo.toml --locked --release \
  -p eskerra-vault-search --bin eskerra-search
rustup target add x86_64-linux-android aarch64-linux-android
./lab/android/search-parity/build-native.sh ../notebox "$ANDROID_HOME/ndk/27.1.12297006"
./lab/android/search-parity/build-native.sh ../notebox "$ANDROID_HOME/ndk/27.1.12297006" arm64-v8a

./lab/android/lab doctor
./lab/android/lab start
./lab/android/lab update
./lab/android/lab launch

mkdir -p lab/android/artifacts/search-parity-{debug,profile}
for run in 1 2 3 4 5; do
  python3 lab/android/search-parity/capture.py desktop ../notebox/target/release/eskerra-search \
    > "lab/android/artifacts/search-parity-debug/desktop-$run.json"
  cp "lab/android/artifacts/search-parity-debug/desktop-$run.json" lab/android/artifacts/search-parity-profile/
done
./lab/android/search-parity/run-lab.sh fts5 5
./lab/android/search-parity/run-lab.sh tantivy 5
./lab/android/search-parity/run-lab.sh fts5 5 1 arm64-profile
./lab/android/search-parity/run-lab.sh tantivy 5 1 arm64-profile
for variant in debug profile; do
  artifacts="lab/android/artifacts/search-parity-$variant"
  node lab/android/search-parity/compare.mjs "$artifacts" --require-tantivy-parity \
    > "$artifacts/comparison.json" || break
done
```

The desktop CLI exercises the same Rust query code and limit as the Tauri command.
The comparison uses desktop run 1 as the reference and includes desktop rebuilds
2–5 to reveal instability in the reference itself. It reports FTS5's actual
order and Tantivy's native order alongside the order after applying the desktop
comparator. Exact matches require the same ordered paths, title, best field,
match count, snippet text and source line numbers.

The ARM64 run builds the app's release-derived `profile` variant with R8 and
resource shrinking, signs it with the Lab key, and installs it under the
separate `com.eskerra.go.lab.testbed.arm64` package. The Lab verifies the
package selected `arm64-v8a` before launching the test. On the x86-64 Lab,
Android translates ARM64 code with its native bridge. These timings describe
the translated build on that emulator.

See the [measurement log](../../../specs/performance/vault-search-parity-logbook.md)
for the experiment and its scope.
