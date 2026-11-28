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
