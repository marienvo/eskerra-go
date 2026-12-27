# Vault search parity logbook

## 2026-11-28 · H01 · Shared Tantivy search on Android

**Classification** Significant for the synthetic corpus. Tentative candidate
for integration once the shared top-200 selection is deterministic.

**Hypothesis** Using the desktop's Tantivy code on Android reproduces its search
results and is practical to run after launch.

**Setup** Eskerra Go `4f26305`, Notebox `5f77b9f8`, Tantivy `0.26.1`, Rust `1.94.1`,
NDK `27.1.12297006`. Pixel 6 Android Lab profile, API 36, x86_64, debug app and
optimized Rust. Five independent test processes and fresh synthetic vaults per
engine. Desktop reference from five independent Linux CLI rebuilds of the same
245 files. Desktop list order uses the actual Notebox comparator with Node
locale `en-US`. This G4 probe lives in instrumentation and the Lab harness.
The shipping app and its FTS5 backend are unchanged.

**Measurement** Index time starts with a fresh vault and ends with a searchable
body index. FTS5 uses normal maintenance passes until all bodies are ready.
Tantivy rebuilds and opens a reader, with native library loading before the
timer. Warm search uses one warm-up per query and seven measured executions of
each of 17 queries per run (595 samples per engine), including conversion into
the probe's JSON payload. All figures describe this corpus and ABI.

| Measurement | FTS5 | Tantivy |
|---|---:|---:|
| Full index median | 249.537 ms | 20.642 ms |
| Warm query median, pooled | 0.559 ms | 0.149 ms |
| Warm query p95, pooled | 6.678 ms | 18.799 ms |
| Broad `bulkfixture` warm median | 6.859 ms (100 results) | 16.341 ms (200 results) |
| `budget AND review` warm median | 0.778 ms (2 results) | 18.921 ms (200 results) |
| Indexed documents | 244 | 239 |
| Index size | 655,360 B | 500,239–501,487 B |
| Instrumentation APK | 1,101,916 B | 5,950,777 B |

- FTS5 build runs in ms were **257.292, 249.537, 250.867, 247.565, 249.022**.
  Peak process RSS through the end of index build (`VmHWM`) in KiB was
  **285868, 297496, 300364, 300360, 300736**.
- Tantivy build runs in ms were **20.339, 22.512, 19.368, 24.243, 20.642**.
  Peak process RSS in KiB was **270944, 271760, 270488, 270464, 270504**.
- High-water RSS minus the process RSS sampled before build was 49.9–53.1 MiB
  for FTS5 and 22.8–24.2 MiB for Tantivy. This is a process high-water
  measurement, which includes instrumentation and process startup.
- The test APK grew by **4,848,861 B (4.62 MiB)** with the stripped x86_64
  library staged. This estimates the addition for one ABI. Release APK/AAB
  size, ARM64, production startup and larger vaults were outside this probe.

### Result comparison

FTS5 matched **1 of 17 query cases** across all five runs. Tantivy matched
**14 of 17** in its native order and **15 of 17** with the desktop comparator
applied in the analysis. Each match covers ordered paths, titles, best fields,
match counts, snippet text and source line numbers.

| Case | Desktop and Android Tantivy | Android FTS5 |
|---|---|---|
| `lisane` | Three hits, `Family Lisanne.md` first | Zero hits |
| `lisanne` | Title `Family Lisanne`, title hit, four matching lines, snippets on source lines 3, 5, 6 | Title `Family contact`, path hit, one match, one snippet shown as line 1 |
| `"budget review"` | Four hits including the desktop's fuzzy alternatives | Two hits |
| `excludedfixture` | Zero hits | Returns the conflict sidecar |
| `collationfixture` | Same five notes. Desktop ordering matches after applying Notebox's comparator to the native results. | Same five in a different order |

Both broad queries reached the Tantivy candidate cutoff. Relative to desktop
run 1, Android returned 25 different members of the 200 for `bulkfixture` and
29 for `budget AND review`. Desktop rebuilds themselves swapped up to 19 and
20 members respectively. The bytewise/native and locale-aware/UI sort differ
on the collation fixture. That explains the extra order mismatch below the
cutoff. At the cutoff, Tantivy's score collector breaks ties using the index's
internal document address before the final UI sort. Sorting the selected 200
cannot recover tied candidates that were dropped.

**Conclusion** The shared engine reproduces matching and result metadata on
the corpus, including cases that expose FTS5's exact candidate gate and
transformed body text. Broad queries are slower in this comparison while
returning more results. Before a backend migration, make selection at the
cutoff deterministic across rebuilds using a shared stable key, and agree on
one cross-platform tie order. Re-run the parity corpus after those changes
and measure a release-like ARM64 build to judge the native size and broad-query
cost on a representative phone.

[Corpus and reproducer](../../lab/android/search-parity/README.md)

## 2026-11-28 · H02 · Deterministic cutoff and ARM64 profile

**Classification** Significant for result parity. Native ARM64 performance remains
pending because the available emulator translates ARM64 instructions on an x86-64 host.

**Change** Notebox commit `aff0663a` adds a raw relative-path fast field to schema
generation 2. The collector orders by descending Tantivy score and ascending
vault-relative path before applying the 200-candidate limit. The final ranking
orders by descending score, best field, and ascending relative path in Unicode
scalar order. The desktop comparator implements the same order. Android's
Tantivy probe calls the shared collector directly.

**Setup** Same API 36 Lab and 245-file corpus as H01. Five independently rebuilt
desktop indexes and five fresh Android processes per engine for each build.
Rust uses the release profile for both ABIs. The release-derived Android
`profile` variant uses R8 and resource shrinking, with test-specific keep rules for
the APIs called by the test APK. The lab verified `primaryCpuAbi=arm64-v8a`;
the native library is AArch64 and the emulator executes it via
`libndk_translation.so`. Warm timings include serialization of the results.
As in H01, the Tantivy timer starts after the JNI library has been loaded.

### Parity

All **17/17** queries matched across every desktop rebuild, Android x86-64 run
and Android ARM64 run, including the native Android result order. Both broad
queries returned the same 200 paths on each platform. The collation case also
matched with no additional Android sort. FTS5 matched **2/17** against the new
desktop order on both variants.

### Performance

| Measurement | x86-64 debug FTS5 | x86-64 debug Tantivy | ARM64 profile FTS5 | ARM64 profile Tantivy |
|---|---:|---:|---:|---:|
| Full index median | 247.075 ms | 21.647 ms | 354.468 ms | 221.516 ms |
| Warm query median | 0.556 ms | 0.148 ms | 0.697 ms | 0.421 ms |
| Warm query p95 | 6.591 ms | 19.199 ms | 4.661 ms | 47.889 ms |
| `bulkfixture` median | 6.800 ms | 16.815 ms | 4.878 ms | 45.154 ms |
| `budget AND review` median | 0.769 ms | 19.467 ms | 0.836 ms | 51.164 ms |

Each warm column has 595 observations. The broad fixture returns 100 results
with FTS5 and 200 with Tantivy. The Boolean fixture returns two with FTS5
and 200 with Tantivy.

- x86-64 FTS5 builds took **239.134, 247.075, 249.904, 242.935, 250.537 ms**.
  Peak RSS in KiB was **298536, 299040, 300048, 300316, 300324**.
- x86-64 Tantivy builds took **24.528, 21.264, 21.647, 20.258, 22.252 ms**.
  Peak RSS in KiB was **275268, 268940, 271296, 271128, 270956**.
- ARM64 profile FTS5 builds took **377.352, 354.468, 356.830, 352.737, 348.558 ms**.
  Peak RSS in KiB was **177552, 177268, 177008, 176964, 177000**.
- ARM64 profile Tantivy builds took **218.819, 221.516, 241.512, 220.603, 225.171 ms**.
  Peak RSS in KiB was **145728, 145532, 145664, 145284, 145552**.
- The ARM64 profile test APK grew from **859,608 B** to **5,159,283 B** when the
  stripped Tantivy library was included, a delta of **4,299,675 B (4.10 MiB)**.
  The target APK stayed separate from the library during this probe.

**Conclusion** The stable path key removes the two cutoff mismatches and aligns
the UI with the native result order. The translated profile run confirms ARM64
build and functional parity. Its broad-query p95 and additional APK size deserve
measurement on native ARM64 hardware before adopting the engine. This probe
changes the test harness only, so the shipped Android app continues to use FTS5.

## 2026-12-27 · H03 · Studio ranking on the FTS5 backend

**Classification** Significant for result order. The app keeps FTS5.

**Cause** A note named like the query could rank below notes that only mention it.
`SearchRanker` added SQLite's `bm25()` as if higher were better, while SQLite returns
lower, negative numbers for better matches. Title and folder matches shared one tier.
The H1 replaced the file name as title. SQLite cut the candidates at 100 on `bm25()`
before ranking, so a name match could be dropped.

**Change** `SearchRanker` uses the tiers, distance boosts and tie order of Notebox's
`ranking.rs`, with the file name as title. `VaultNameRelevance` scores all names per
field, with typos, outside FTS5. Tokens combine with OR and the limit is 200, as in Studio.
The index schema is unchanged.

**Setup** Notebox `48b266d3`, the H01 corpus, API 36 x86_64 Lab, debug app, one run per
version against one desktop reference.

| Measurement | Before | After |
|---|---:|---:|
| Same paths in the same order | 6 of 17 | 10 of 17 |
| Same first result, of the 11 queries with desktop results | 6 | 11 |
| Typical query median | 0.4–1.0 ms | 1.7–3.4 ms |
| `bulkfixture` median | 7.56 ms (100 results) | 22.75 ms (200 results) |

Scoring and shortlisting 5,000 synthetic names that all match took about 117 ms in the
same debug build.

**Remaining differences** Typos in body text are not matched (`lisane`, and `and` in
`budget AND review`); Studio ranks those below name matches. Five queries return a file
that Studio does not index: `.markdown`, `.MD`, oversize, invalid UTF-8 and sync-conflict
files. That is file eligibility, not ranking.
