# Noteflow switch and landing logbook

Metric: the number of distinct pictures the window shows after one action, and the time until the
last one. One action should give one change; every further change is a visible pop-in.

Reproduce with `./lab/android/lab test --class com.eskerra.go.perf.NoteflowSwitchFlickerTest`. The
probe seeds a synthetic vault (5 noteflows, about 1400 notes), drives the real `MainActivity` and
samples the window with `PixelCopy` every few milliseconds. The test output holds the timings and,
for the first actions, the frames as base64 PNG.

Conditions: Android Lab (Pixel 6 profile, API 36, x86_64), debug build. Compare the numbers with each
other, not with a phone.

## 2026-12-24 - H01: a switch is published in stages

**Finding.** A switch changed the header at once, then waited for a full vault scan and a walk for
`.flow` files, then showed the hub without its week row, then filtered the inbox from an effect one
frame later, then showed the row, whose cells each parsed their Markdown separately.

**Change.** `LoadTodayHub.cached` answers a switch from memory and the full load follows. The row is
read and parsed before the single state update. The inbox follows the hub from its ViewModel scope.
Other hubs are parsed ahead after each full load.

## 2026-12-24 - H02: replaced text slides open

**Finding.** With H01 fixed, some switches still had 7 to 8 tiny changes over about 130 ms: the
Markdown library puts `animateContentSize` on every text by default, which clips new text to the old
width. **Change.** Animation off in the shared vault renderer, so also in the note reader.

| Switch (14 per run) | Before | H01 | H01 + H02 |
| --- | --- | --- | --- |
| Visual changes | 3-11 | 1-9 | 1 |
| Last change | 123-302 ms | 63-278 ms | 65-107 ms (later run: 81-157 ms) |

**Classification:** Significant, both.

## 2026-12-24 - H03: Home builds up on launch

**Finding.** Launch showed the inbox (or, by a race, a false "No inbox notes yet") with "Loading
vault...", then the header pushed it down, then empty columns, then the text.

**Change.** Snapshot Markdown is parsed before publishing, an unread inbox is not called empty, an
empty inbox no longer flashes a spinner on refresh, and Home waits for both parts (at most 400 ms).

| Launch | Before | After |
| --- | --- | --- |
| Visual changes, 4 starts | 5, 5, 5, 6 | 4, 4, 4, 4 (window, menu, input, Home) |
| Home complete, 4 starts | 245-363 ms | 244-351 ms |
| Cold launch-settled, median of 7 | 786 ms | 767 and 766 ms (two rounds) |
| Cold input-ready, median of 7 | 824 ms | 811 and 811 ms |

The cold runs used the small lab workspace (8 notes). **Classification:** Significant for the number
of changes, No significant difference for launch time, which was the aim.

## Not improved

Returning from a note to Home was already one content change and still takes about 180-220 ms in
this debug build: that is composing Home again. The top-left button changes about 150 ms earlier.
A next step would be to measure this in a release-like build before splitting the hub body into
separate lazy items.
