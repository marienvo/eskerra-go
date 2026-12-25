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

## 2026-12-25 - H04: Home composes the whole noteflow

**Finding.** Returning to Home and switching took longer the longer the noteflow was. Home was a
`LazyColumn`, but the noteflow was one item in it, so every line was composed before the first
picture. The long one also popped in on return: its parsed text had left the shared cache.

**Change.** One item per block of text, at most 5 list lines each, with the parsed text carried by
the state. The look is unchanged: a 7200 px tall screenshot with headings, a callout, a table, code,
a quote and ordered, nested, task and loose lists is pixel-identical before and after.

Reproduce with `./lab/android/lab test --class com.eskerra.go.perf.LongNoteflowTest`. "Lists" and
"Mixed" have 150 lines in each of 3 columns, "Alpha" about 5. Four runs each; ms until the last
change. Returning also shows the back button leave (under 0.1% of the picture), counted here.

| | Before | After | After, 30 lines per column |
| --- | --- | --- | --- |
| Switch to Alpha (short) | 77-120 | 70-121 | 80-133 |
| Switch to Lists | 766-1178 | 104-127 | 110-124 |
| Switch to Mixed | 613-632 | 148-153 | 120-142 |
| Return to Alpha | 147-198 | 128-185 | 142-184 |
| Return to Lists | 132-401 (partly drawn) | 191-218 | 172-196 |
| Return to Mixed | 640-736 | 112-131 | 110-124 |
| Changes, switch / return | 1 / 2-3 | 1 / 2 | 1 / 2 |

What is left follows the screen, not the length: Mixed starts with a callout and a table. Returning
to Lists also has to clear away a 450-line note. 10 lines per block gave 125-149 ms for Lists, 3
gave 91-111 ms; 5 is the middle. Over all later runs one return to Lists
in 20 took 1062 ms; it did not come back in the 8 after it and is not explained. The view model needs 5-7 ms from tap to published state, so moving
that off the main thread was not worth it.

Cold launch-settled, median of 7 on the small lab workspace: 763 ms after against 730 ms before in
one round, 729 against 726 ms in a second. No difference that repeats. A start still has 4 changes.

**Classification:** Significant for switching and returning, No significant difference for launch.

## 2026-12-25 - H05: a switch during a sync waits for the rescan

**Finding.** A sync ended by dropping the shared registry and scanning again. Without a registry a
switch cannot paint from memory, so the whole old noteflow stayed until the scan was done. Reading
commit times (new since #127) ran inside that scan, and every sync also threw the known times away.

**Change.** A sync keeps the registry and scans incrementally. Commit times are looked up in the
background after the scan. `LoadTodayHub.cached` finds the flows itself when no full load has ended.

Reproduce with `./lab/android/lab test --class com.eskerra.go.perf.NoteflowSwitchDuringSyncTest`
(about 1650 notes; it repeats the last step of a sync, not the network part). Four switches per run.

| | Before | Before, no history | After, two runs |
| --- | --- | --- | --- |
| Commits after the notes | 3000 | 0 | 3000 |
| Switch during the rescan | 2830-2901 ms | 406-443 ms | 9-207 ms |
| Rescan | 2836-2906 ms | 415-445 ms | 35-236 ms |

**Classification:** Significant.

## Not improved

These are debug numbers. A release-like build on a phone has not been measured. One paragraph is
never cut, however many lines it has, and neither is a single list item with everything nested in it.
