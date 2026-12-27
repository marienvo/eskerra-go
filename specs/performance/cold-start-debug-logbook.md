# Cold-start performance logbook

Measurement trail for eskerra-go startup work. The durable destination for anything that becomes a
boot invariant is [`specs/architecture/boot-optimization.md`](../architecture/boot-optimization.md);
this file is the evidence.

Metric definitions used throughout:

- **launch-settled** — process start (`Process.getStartElapsedRealtime()`) to the moment
  `onLaunchSettled` dismisses the splash. This is the sacred-path number: the splash deliberately
  holds past first frame ([`AppLaunchSettled.kt`](../../app/src/main/java/com/eskerra/go/app/AppLaunchSettled.kt)),
  so first frame alone understates what the user waits for. Captured with a **temporary** `Log.i`
  in `MainActivity.onLaunchSettled`, applied identically to both builds and reverted afterwards.
- **TotalTime** — `adb shell am start -W` TotalTime, i.e. to first frame (the splash frame).

- **input-ready** — process start to the first layout of the persistent “Write a new inbox
  note…” input. This is the input-first milestone; it is separate from launch-settled, which
  continues to govern deferred work.

---

## 2026-09-13 — H11: installable optimized profile build

**Change.** Added a debug-signed `profile` build type with the production application ID,
resource shrinking and R8 enabled, Profile Installer, `scripts/install-profile.sh`, and a checked-in
input-ready baseline profile. The profile variant builds successfully with R8. JGit's desktop-only management/Kerberos integrations
are explicitly excluded from Android shrinker analysis; JGit, Media3, Sentry and serialization
metadata remain kept.

**Startup design review.** The new Profile Installer dependency and profile build type are needed
to measure the optimized build used on the phone. Neither creates startup work; Profile Installer
applies packaged profile data ahead of normal app execution. The expected performance gain is less
interpreter/JIT work and resource/code shrinking; compare debug and profile on the same vault with
seven cold starts.

**Measurement status: Pending.** The APK is built, but no device is available to install and
compare it in this environment.

---

## 2026-09-13 — H10a: lazy Media3 connection

**Change.** `Media3PodcastPlayerDriver` no longer binds `PodcastPlaybackService` in its
constructor. It connects only for a controller action or an explicit live-session check.

**Measurement status: Pending.** Device comparison remains unavailable in this sandbox.

---

## 2026-09-13 — H09: input-first splash dismissal

**Hypothesis.** The inbox composer has no startup I/O dependency, but the splash waited for inbox
and Today Hub loading to settle. Releasing at its first layout should make typing available before
the vault-derived content is finished.

**Change.** The splash condition now releases at the first `ShellNewNoteInput` layout trace mark.
Today Hub snapshots paint without waiting for a registry cache, using an empty temporary registry
until revalidation provides wiki-link resolution.

**Measurement status: Pending.** Compare seven cold starts on the usual device with
`scripts/measure-cold-start.sh 7 after-h09`; manually verify immediate tap/type, share-intent
prefill, Episodes-first startup, and NeedsSetup.

**Conclusion.** The snapshot fallback is regression-tested. Device validation remains required
for the actual input-ready result and route-specific behavior.

---

## 2026-09-13 — H08: defer vault-search index maintenance

**Hypothesis.** The initial FTS maintenance opens SQLite and walks the vault at composition time,
contending with snapshot decode and the registry scan that determine when content settles.

**Change.** Initial maintenance and the existing five-minute foreground loop now begin only after
`launchSettled` plus one rendered frame. The loop cadence is otherwise unchanged.

**Measurement status: Pending.** ADB is unavailable in this sandbox. Compare
`scripts/measure-cold-start.sh 7 after-h08` against the previous build on the same device and
confirm from `BootTrace` that index work starts after `launch-settled`.

**Conclusion.** The startup ordering is unit-tested; the timing result remains unclaimed pending
the physical-device measurement.

---

## 2026-09-13 — H07: defer branch reconciliation until after content settlement

**Hypothesis.** Reconciliation was launched at composition time and could fetch from the network
while registry restore and scanning still owned the splash path. Starting it only after
`launchSettled` and one rendered frame should remove that contention.

**Change.** The boot effect now gates reconciliation on settlement plus `withFrameNanos`; its
alignment uses already-fetched refs (`fetchIfNeeded = false`). Reconciliation takes the same
process-wide `GitSyncMutex` as every other checkout/fetch/push mutation. The immediately following
full auto-sync remains responsible for fetching remote refs.

**Measurement status: Pending.** A same-device seven-run before/after comparison cannot run in
this sandbox because ADB cannot start. Run `scripts/measure-cold-start.sh 7 after-h07` against the
baseline-input-ready build on the normal physical device; confirm in `BootTrace` that no branch
alignment or fetch occurs before `launch-settled`.

**Conclusion.** The ordering and no-fetch contracts are covered by unit tests; performance impact
is intentionally unclaimed until the device comparison is recorded.

---

## 2026-09-13 — telemetry baseline and input-ready milestone

**Change.** Added the `input_ready` cold-start phase from the first laid-out shell input through
the persisted sample, aggregate, Sentry payload, and measurement script. The first telemetry
window now reports as soon as it has five samples; later windows remain weekly. Existing
serialized samples are intentionally discarded because their older field layout cannot represent
the new phase.

**Measurement status: Pending.** This environment has no usable device connection: `adb` cannot
start its daemon under the sandbox. `SENTRY_AUTH_TOKEN` is also absent, so the project key could
not be fetched and no event-arrival check was attempted. Run `scripts/measure-cold-start.sh 7
baseline-input-ready` on the usual physical device after placing the active project DSN in the
gitignored `local.properties`; then record the raw results here.

**Conclusion.** The instrumentation and its unit tests are ready, but there is deliberately no
claimed performance result until the same-device baseline is collected.

---

## 2026-08-02 — H01: boot's forced remote fetch sits on the startup path

**Context.** Verification measurement for the always-on-sync work (now retired plan; behavior lives in
[`specs/architecture/sync-hardening-and-recovery.md`](../architecture/sync-hardening-and-recovery.md)),
which moved the boot sync behind launch settlement. The plan asked only that cold start **not
regress**; the measurement found a sizeable improvement instead, so it is recorded as a hypothesis
result rather than a pass/fail gate.

**H01.** The pre-Phase-C boot path ran `refreshShellStatusQuietly(forceRemote = true)` from a
`LaunchedEffect(config)` at composition time. `forceRemote = true` skips the 30 s debounce, so every
cold start performed a **git fetch over the network** while the vault scan and inbox load — the work
launch settlement actually waits on — were still running. Deferring all sync work until after
launch-settled should therefore shorten launch-settled, not merely leave it unchanged.

**Change measured.** Phase C steps 1–3 (commits `992ee11`, `3f22127`, `634a8bb`, `e6fa68b`):

- before: `LaunchedEffect(config) { appSyncViewModel.refreshShellStatusQuietly(forceRemote = true) }`
- after: `LaunchedEffect(launchSettled) { …guard…; withFrameNanos { }; appSyncViewModel.requestAutoSync() }`

**Conditions.** Same device, same build type, same vault, same session, back-to-back.

| | |
|---|---|
| Device | Stellar-M6 (L768), Android 15, physical, USB |
| Build | `:app:installDebug` (**debug build** — absolute numbers are inflated; trust the relative delta) |
| Vault | 1232 `.md` files under `files/workspace` |
| Procedure | `am force-stop` → poll `pidof` until the process is gone → 2 s settle → `logcat -c` → `am start -W` |
| Validity filter | only runs reporting `LaunchState: COLD` **and** a launch-settled marker are kept; anything else is discarded and retried |
| before | `992ee11` (Phase C step 1: wiring only, boot sync not yet moved) |
| after | `e6fa68b` (Phase C complete) |

**Results** (ms):

| Metric | Build | n | median | mean | min | max |
|---|---|---|---|---|---|---|
| launch-settled | BEFORE | 10 | 4224 | 4427 | 4087 | 5397 |
| launch-settled | AFTER (run 1) | 10 | 3408 | 3458 | 3125 | 4121 |
| launch-settled | AFTER (run 2, A-B-A) | 7 | 3323 | 3403 | 3160 | 3857 |
| TotalTime | BEFORE | 10 | 4468 | 4709 | 4312 | 5731 |
| TotalTime | AFTER (run 1) | 10 | 3676 | 3717 | 3470 | 4354 |
| TotalTime | AFTER (run 2, A-B-A) | 7 | 3631 | 3694 | 3493 | 4065 |

**Deltas (median):** launch-settled **4224 → 3388 ms = −836 ms (−19.8 %)**;
TotalTime **4468 → 3631 ms = −837 ms (−18.7 %)**.

**Classification: Significant.**

**Why this is trusted.** The improvement was surprising (the plan only predicted "no regression"), so
the order was checked for drift with an **A-B-A** design: after → before → after. The two AFTER
blocks agree closely (median 3408 / 3323), and the BEFORE block sits ~800 ms above both, so this is
not a warm-up or thermal artifact. The distributions barely overlap (BEFORE min 4087 vs AFTER max
4121 on launch-settled).

**Conclusion.** Moving the boot sync behind launch settlement did not cost startup time — it
**removed ~840 ms of network work from the startup path**. The old forced `fetch` was a real
violation of the startup invariant hiding in plain sight: it was framed as a cheap "status refresh
for the shell indicator", but `forceRemote = true` made it a debounce-skipping network round trip on
every cold start. Phase C both added the boot/foreground sync behavior and fixed that.

**Caveats.**

- Debug build; absolute numbers are not release numbers. The relative delta is the result.
- Network-dependent: the BEFORE build's cost is a remote `fetch`, so its penalty varies with
  connectivity. On a fast network the gap would narrow; offline it could widen (timeouts).
- The device intermittently reported `LaunchState: UNKNOWN (0)` instead of `COLD` for stretches of
  consecutive attempts (worst case 23 discards before 7 good runs). Those attempts are excluded, not
  averaged in. Cause not investigated — it did not correlate with either build.

**Next.** No follow-up hypothesis queued. If startup work resumes, the open question is where the
remaining ~3.4 s goes: the gate's three layers and the note-registry cache path
(`boot-optimization.md` §note-registry cache) are the obvious next seams to instrument, on a
release-ish build.

---

## 2026-08-12 — Phase breakdown of the remaining ~3.3 s (measurement only)

The previous entry left one open question: where the remaining time goes. This entry answers it.
**No behavior changed** — instrumentation was added, the launch was measured, and the numbers below
are the new baseline that later hypotheses get compared against.

**Conditions.** Same physical device and procedure as the 2026-08-02 entry, debug build, vault of
**1161** `.md` files. Driven by `scripts/measure-cold-start.sh 7`, which discards any run not
reporting `LaunchState: COLD` or lacking a launch-settled marker. Raw per-run traces:
`.perf/cold-start-before.log`.

**Result.** launch-settled median **3269 ms** over 7 cold runs (min 3119, max 4962).

| Phase | Median | Min | Max |
|---|---|---|---|
| Process start → `activity.onCreate` | 618 | 614 | 795 |
| DI construction (main thread) | 155 | 154 | 187 |
| First composition → gate start | 270 | 181 | 346 |
| Gate resolve | 114 | 87 | 151 |
| **Registry snapshot read** | **743** | 678 | 1627 |
| First vault scan | 367 | 173 | 2100 |
| Scan end → launch-settled | 608 | 348 | 1109 |
| **Total (launch-settled)** | **3269** | 3119 | 4962 |

**Two findings, one of which contradicts the pre-measurement ranking.**

1. **The cache hit path is the dominant cost, not a cache miss.** `registry.current` — reading and
   decoding `note_registry_snapshot.json` — costs 678–1627 ms on *every* launch. On fingerprint-hit
   runs the incremental scan works exactly as designed (`hadMemoBase=true`, `reRead=0`,
   `memoHits=1161`, 173–367 ms), so the scan is not the problem; deserializing the snapshot is.
   `SnapshotNoteJsonCodec` reads the whole file into one `String`, splits it character by character
   into top-level objects, and allocates substrings per note; `NoteRegistry.fromNotes` then sorts
   the full list again. Run 4 shows the shape clearly: fingerprint hit, snapshot hit, and still
   4309 ms because the snapshot read alone took 1627 ms.

2. **A fingerprint miss invalidates the gate and the registry snapshot together.** Runs 1 and 3
   reported `gate.fingerprintRead hit=false`; both then had `hadMemoBase=false` and re-read all
   1161 files (2100 ms and 1031 ms). Because `GateFingerprintComputer` includes `.git/HEAD` and the
   branch ref, any commit or pull invalidates all four cold-start caches at once.

**Classification: not applicable** — measurement only, no change to compare.

**Also observed, outside the splash path.** After sync, `ManualSyncNow` calls `invalidate()` then
`refresh()`, which consistently produces `hadMemoBase=false` and a full re-read of all 1161 files
(visible around the 8 s mark in every run). It does not block the splash, but it is repeated work
worth removing.

**Next.** Ranked by measured size, not by guess:

- `H04` — make the registry snapshot cheaper to load. It is the largest single cost and it is paid
  on the good path, so it dominates the achievable win.
- `H05` — decouple snapshot *usability* from the git fingerprint. The scanner re-verifies mtime and
  size per file, so a stale snapshot is safe as a memo base even when the fingerprint moved; that
  removes the 2100 ms worst case without weakening freshness for what is displayed.
- `H06` — stop the post-sync `invalidate()` from discarding a usable memo base.

Note that the pre-measurement favourite (the `current()`/`refresh()` mutex race deciding whether the
scan gets a memo base) turned out to be real but secondary: it only bites on fingerprint-miss runs,
which `H05` addresses more directly.

---

## 2026-08-12 — H04: skip and defer registry snapshot writes

**H04.** An unchanged incremental scan rewrites the same registry snapshot synchronously before
launch can settle. Skipping identical registries and launching changed snapshot saves on a
supervised I/O scope should remove almost all of `registry.refresh − scanner.scan` from unchanged
cold starts without changing the registry published to readers.

**Change ready for measurement.** Commit `d506107` compares the fresh registry with the memo base,
skips identical saves, and runs required saves outside the refresh critical path. Tests cover an
unchanged snapshot, changed and absent memo bases, deferred execution, and an isolated save failure.

**Conditions.** The before data is the 2026-08-12 physical-device/debug-build baseline above: 1161
notes, 7 valid cold starts, with write attribution available for 5 fingerprint-hit runs in
`.perf/cold-start-before.log`. No after run could be collected in this session: `adb devices -l`
reported no connected device, and no local Android emulator/AVD was available.

| Metric | Before | N before | After | N after |
|---|---:|---:|---:|---:|
| launch-settled median | 3269 ms | 7 | Pending | 0 |
| snapshot write (`registry.refresh − scanner.scan`) median | 648 ms | 5 | Pending | 0 |

**Classification: Pending.**

**Conclusion.** The implementation and full quality gate are complete, but its startup effect is
not yet established. Install commit `d506107` or later on the same device and run
`scripts/measure-cold-start.sh 7 after-snapshot`; do not treat the expected write reduction as a
measured result.

## 2026-08-12 — H05: decode the snapshot with one cursor

**H05.** The shared snapshot decoder performs repeated whole-object searches, copies one substring
per note object, and always allocates builders while unescaping. A single advancing cursor with a
no-escape fast path should reduce `registry.current` while preserving the exact registry/inbox wire
format and legacy snapshots without `sizeBytes`.

**Change ready for measurement.** Commit `880ea28` parses fixed-order note fields directly from the
source string, uses constant field tokens and a substring fast path for unescaped values, and skips
registry sorting after an O(n) sortedness check. All registry/inbox codec and corrupt-file store
tests pass, including literal-backslash, unterminated-string, legacy, delimiter-in-snippet, and
hand-written unsorted-registry cases.

**Conditions.** Same intended A/B conditions as H04. The before data is the 2026-08-12
physical-device/debug-build baseline (1161 notes, 7 valid cold starts). The after measurement is
blocked by the same absent Android device/emulator, so no substitute benchmark is presented as cold
start evidence.

| Metric | Before | N before | After | N after |
|---|---:|---:|---:|---:|
| launch-settled median | 3269 ms | 7 | Pending | 0 |
| registry snapshot read median | 743 ms | 7 | Pending | 0 |

**Classification: Pending.**

**Conclusion.** Format compatibility and failure handling are verified, but the decoder's cold-JIT
device cost remains unknown. Complete the shared seven-run after measurement before updating the
boot architecture spec or classifying either H04 or H05 as significant.

## 2026-12-27 — Start on a Board (workspace title bar)

**Question.** The stored noteflow/Board choice is now read before Home and the compose pill are
drawn, and a start may land on a Board. Does either make a cold start slower?

**Conditions.** Android Lab emulator, debug build, small synthetic vault with one 12-card Board.
Baseline is `origin/main`. Runs alternate baseline and branch; each set is 8 force-stop starts after
2 discarded ones. Metric: `BootTrace` launch-settled.

| Start | Sets (median, ms) | N |
|---|---|---:|
| noteflow, `origin/main` | 921, 895 | 16 |
| noteflow, branch | 895, 881 | 16 |
| Board, branch | 835, 824 | 16 |

A single start on the Board without a note registry snapshot settled after 1221 ms and then filled
the cards.

**Conclusion.** No regression visible at this vault size. Emulator figures say nothing about
absolute device cost, or about a Board with many notes.
