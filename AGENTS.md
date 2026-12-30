# AGENTS.md

Canonical agent instructions for **eskerra-go** (Android/Kotlin/Jetpack Compose).

Shared conventions (language, quality, specs discipline, testing, skills, git guardrails) are synced from the sibling **notebox** repo. Re-sync with:

```bash
/path/to/notebox/scripts/sync-shared-conventions.sh /path/to/eskerra-go
```

Do not edit synced `.cursor/rules/{language,quality,specs,testing}.mdc`, `.cursor/skills/`, `.claude/settings.json`, or `.claude/hooks/` in this repo — change them in **notebox** and re-run the script.

`plan-next-pr` is now **synced from notebox** too (edit it there). Its notebox-only paths/gates are wrapped in `repo-specific` marker blocks that the sync strips, leaving eskerra-go's gradle/G-taxonomy fallbacks — so re-syncs keep it in step with notebox.

The genuinely **repo-local** skills (not in the sync manifest, so they survive re-syncs and must be edited here) are the review skills — `review-markdown-integrity-data-loss-prevention`, `review-state-consistency-coroutine-safety`, `review-architecture-drift-responsibility-boundaries` — and `android-performance-debug-loop`.

## Project-specific rules

Architecture style (hybrid layering + feature slices) and placement rules for new code: [`specs/adr/001-hybrid-layering-and-feature-slices.md`](specs/adr/001-hybrid-layering-and-feature-slices.md).

- UI code must not read files directly.
- UI code must not call Git directly.
- Composables receive state and callbacks only.
- ViewModels depend on repositories or use cases, not Android Context.
- Git operations live only in `data/git`.
- Markdown parsing and wiki-link resolution live outside UI.
- Editability is a domain rule (`NoteEditability`): inbox notes, notes directly in a Board and the weeks of a noteflow editable, all other notes read-only except the dedicated dated-note first-H1 read-status toggle and
  the inbox **Mark done** action (dated-note first H1, or striking an action or reminder token).
- **Git sync channels** (see [`specs/architecture/sync-hardening-and-recovery.md`](specs/architecture/sync-hardening-and-recovery.md)):
  - Vault sync (`ManualSyncNow`): commits all safe local changes, auto-merges on divergence with conflict sidecars, recovers interrupted Git ops before proceeding. Triggered by the sync button **and by every note write** (create/save/delete), **on boot**, and **on every foreground return**, through `VaultSyncCoordinator`: writes are bundled (30 s quiet, at most 2 minutes), leaving the app and the network coming back push at once, and failures show only as the shell dot.
  - All git mutations share one mutex, held only for local work; a second lock serializes sync runs. Every integration first commits the working tree in the same locked section.
  - When notifications are enabled, a network-constrained WorkManager job requests full sync about every 15 minutes, subject to Android delays. Boot and foreground return also run a **full auto-sync**; boot's is deferred until after launch settles so no Git or network work sits on the startup path (see [`specs/architecture/boot-optimization.md`](specs/architecture/boot-optimization.md)).
- Full-text search uses **Android's bundled SQLite FTS5** (`SQLiteOpenHelper`). See [`specs/plans/android-vault-notes-rebuild-plan.md`](specs/plans/android-vault-notes-rebuild-plan.md) (Phase 7) for the index schema, reconcile strategy, and ranker tiers.
- Several repositories can be on the device; one is active, all are synced. State about one repository is keyed by its path. See [`specs/architecture/repositories.md`](specs/architecture/repositories.md).
- **Module size budget — touch it, tidy it.** Any `.kt` file under `app/src/{main,test,androidTest}/java/` that your change touches must end no larger than `max(400, the line count it had at the merge base)`: a file at or under 400 may never cross 400, and a file already over 400 may only shrink or stay equal. Renamed/moved files inherit the old path's merge-base size; brand-new files have a hard 400-line ceiling; untouched files are left alone. Pre-existing large files are pinned in [`scripts/module-budget-baseline.json`](scripts/module-budget-baseline.json) and that cap **only ratchets down** — `update-module-budget-baseline.sh` will never raise a cap or add an entry for a grown file. Pinning a new large file is a deliberate manual edit of the baseline JSON, justified in the commit message. `./scripts/check-module-budgets.sh` enforces this in CI. See [`specs/team-scalability/README.md`](specs/team-scalability/README.md).
- Every feature slice must include at least one unit test for domain/data behavior.

## Key invariants

**Startup performance:** first screen render is the sacred path. Defer vault scans, git
`fetch`, RSS refresh, markdown parsing, and indexing until after the first frame; use
last-known cached state for first paint, then refresh in the background. Nothing expensive
runs before launch is settled. Authoritative detail:
[`specs/architecture/boot-optimization.md`](specs/architecture/boot-optimization.md)
(app gate, note-registry cache, launch-settled conditions).

**Releases:** `versionName` and `versionCode` are canonical in `app/build.gradle.kts`. Builds never
bump them or edit tracked files. After green main CI, each merged non-automation PR gets one
generated minor-bump PR by default; `version:hotfix` selects patch and `version:none` suppresses the
bump for wholly non-shipping changes. The labels are mutually exclusive and automation never bumps
major. Any agent creating a PR must inspect the complete diff and add the applicable non-default
label to the GitHub PR itself: use `version:none` only when no shipped Android behavior or release
artifact can change (for example docs/plans/agent instructions/PR templates/test-only changes), use
`version:hotfix` for an urgent patch, and otherwise set neither label. When uncertain, allow the
default minor bump. Generated release metadata is expected review output—flag only
policy/versionCode/marker/allowlist drift. Full contract:
[`specs/rules/release-versioning.md`](specs/rules/release-versioning.md).

## Proposing new work

When proposing a new dependency, provider, startup initialization, background process,
persistent cache, or file/vault scan, state: (1) why it is needed, (2) whether it is on
the startup path, (3) whether it can be deferred, (4) the performance risk, (5) how it
should be measured. Before adding work to the startup path, first consider: deferring it,
caching the result, doing less work, reducing frequency, limiting the data set, or lazy
loading.

## Change process

Every change declares one change type (G1–G5) per
[`specs/rules/change-safety.md`](specs/rules/change-safety.md) (binding) — the type sets the
required context, tests, reviewer, and whether an agent may drive it. That file also holds
the green/yellow/**red** file-access tiers (sync/vault-write internals, guardrail ratchets,
CI, and hooks are red: extra caution — include them in the task allowlist and meet the
G3/G5 bar; agents always apply, never "propose only") and the delegated work-order +
report format. Three repo-local review skills back it
up: `review-markdown-integrity-data-loss-prevention` (any Markdown/vault write path),
`review-state-consistency-coroutine-safety` (ViewModels, `StateFlow`, coroutine races), and
`review-architecture-drift-responsibility-boundaries` (layer seams, god modules, ownership).

A critical or overdue high Dependabot alert, or a red `main`, freezes merging: only a PR labeled
`fixes-main` may merge. See `change-safety.md` § Main freeze. New dependency versions must be at least
3 days old ([`SECURITY.md`](SECURITY.md)).

## Execution persistence

- An execution request authorizes routine technical decisions, necessary test changes, and revisions to stale plans within the agreed outcome. Continue implementation, tests, and documentation without renewed approval. Ask only for a material product decision, indispensable missing information, or new authority. Planning-only requests and the active interaction mode govern scope.
- When a plan premise changes, replan in session and continue. Extend task-generated allowlists when necessary and explain why; respect user-imposed limits. Split mixed change types into reviewable changes without waiting for a human to apply them.
- Missing reviews, devices, services, or failing checks block only dependent steps. Record pending work and evidence; do not claim required verification or review succeeded when it did not.

When a user asks an agent to implement a plan or complete work, the task is not complete until
every authorized, executable step is done. A blocker applies only to the operation that actually
needs the missing input, access, hardware, or approval; it must not silently end independent work.

- A missing device, credential, telemetry result, or external response blocks only that validation
  or external operation. Record it precisely as pending, then continue code, tests, documentation,
  and other plan steps that do not depend on it.
- Before a final answer, inventory the remaining plan steps. Continue whenever an authorized step
  is still executable; do not present partial progress as a completed plan.
- Ask the user only when a choice materially changes the outcome, or when a destructive or external
  action needs new authority. Complete all already-authorized work first.
- If a skill appears to require a pause or a stop, name its exact instruction and apply it no more
  broadly than its stated scope. A scoped verification stop does not cancel the wider task.

## Observability

Sentry conventions (what is actually sent today: SDK init, tags, the one breadcrumb) live
in [`specs/observability/README.md`](specs/observability/README.md). Renaming a telemetry
event, tag, or fingerprint updates that spec **in the same change**.

## Branding / launcher icons

Launcher mipmaps live under `app/src/main/res/mipmap-*` (adaptive foreground PNGs + `mipmap-anydpi-v26` XML). Play Store / web exports are in [`branding/`](branding/) when present.

When the logo changes, replace `branding/logo-e.svg` and run `./scripts/generate-brand-app-icons.sh`. The SVG and generator are local to this repository; do not link them to another codebase. Keep these intentional surfaces separate:

- `values/ic_launcher_background.xml` — `#312B2B` (brand-red-tinted dark gray)
- `mipmap-*/ic_launcher_brand_foreground.png` — white launcher and splash mark
- `values/colors.xml` (`splash_background`) — `#000000` (system splash + post-splash window background)
- `drawable/ic_splash_logo.xml` — white logo with 35% inset on `ic_launcher_brand_foreground`

Do not reintroduce a `_android/` staging folder; commit assets directly under `app/src/main/res/`.

## Specs

Non-obvious decisions and product boundaries live under [`specs/`](specs/). See also [`.cursor/rules/project-conventions.mdc`](.cursor/rules/project-conventions.mdc).

## Git hooks (no npm/Husky)

Enable the main-branch guard once per clone:

```bash
git config core.hooksPath scripts/githooks
```

**Before the first commit in any session, verify it is active** — `git config core.hooksPath`
must print `scripts/githooks`. A fresh clone or worktree has it unset, and an unset hooksPath
commits silently to `main` with no warning (this has happened: an agent committed two G2 changes
directly to `main` before noticing). If unset, run the command above before committing anything.

## Commands

Gradle requires **Java 17** (CI uses Temurin 17). Use `./scripts/gradle.sh` for local and agent runs — it picks JDK 17 automatically when `JAVA_HOME` is unset. Plain `./gradlew` is fine when JDK 17 is already your default (as in CI).

### Quality gate (before marking work complete)

Run these in order; resolve all failures before finishing. Matches the CI verify job in `.github/workflows/android-ci.yml`.

```bash
# Module size budgets (requires jq)
./scripts/check-module-budgets.sh

# Minimum gate for Kotlin/UI or Gradle script changes
./scripts/gradle.sh :app:ktlintCheck :app:lintDebug

# Full gate when domain, data, or logic changed
./scripts/gradle.sh :app:ktlintCheck :app:lintDebug :app:testDebugUnitTest
```

After a deliberate module split, refresh caps with `./scripts/update-module-budget-baseline.sh` and commit `scripts/module-budget-baseline.json`.

Do not rely on CI to catch ktlint or Android lint violations.

### Context efficiency

Command output stays in the context for the rest of the session, so print only what the next step needs.

- Send Gradle, test, and CI output to a log file outside the repository. Print the exit code, the
  log path, and one line per failure:

  ```bash
  log="$(mktemp)"
  status=0
  ./scripts/gradle.sh :app:testDebugUnitTest >"$log" 2>&1 || status=$?
  echo "exit $status, log: $log"
  grep -E "FAILED|BUILD|went wrong|^e: " "$log" || true
  (exit "$status") # Pass the result on to the caller.
  ```

- **Complete errors take priority over short output.** Do not cut off a list of failures. Read the full
  message of each failure in the log, one part at a time if there are many.
- Judge a command by its own exit code, not by that of a `grep` or `head` after it.
- Search for the symbol or section first, then read that part of the file. Read a whole file when the
  change depends on all of it, such as a binding spec.
- Limit other long lists with `--limit`, `--jq`, or `head`, and say so when a result was cut off.

### Android development and device testing

Use [the Android Lab](lab/android/README.md) by default. Start with
`./lab/android/lab doctor`, then `start`, `update`, and `launch` on the same CLI.
Use its UI, screenshot, log, smoke, and instrumentation commands to verify behavior.
Every device action must pass the lab verifier. Generic install scripts, Gradle
connected-device tasks, and unscoped ADB can reach other devices. A physical device
requires explicit user authorization.

Keep the lab signing key and app data across sessions. Use only synthetic data.
Save a snapshot before a destructive experiment and restore one only when the
scenario requires reverting disk and app state. The lab runbook covers conflicts,
reset, and when host access is needed.
