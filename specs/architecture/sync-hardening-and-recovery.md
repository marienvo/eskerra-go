# Sync hardening and recovery

## Product rules

- Vault sync (`ManualSyncNow`) commits all safe local working-tree changes, fetches and fast-forwards when behind, and auto-merges divergence with conflict sidecars where the remote remains canonical.
- Every request is for all repositories with a remote; see [repositories.md](repositories.md#sync).
- It is triggered by the sync button, every note write, boot, foreground return, leaving the app, and the network coming back. Requests coalesce; automatic requests fail silently to the shell dot. Timing is described under [Delivery](#delivery).
- Boot sync is deferred until launch has settled and is never on the first-render path. When notifications are enabled, a unique network-constrained WorkManager job requests a vault sync every 15 minutes; Android may delay it. Existing pending work is reconciled instead of duplicated, and blocked sync is not automatically retried.
- Every JGit mutation shares the process-wide `GitSyncMutex` (see [Locking](#locking)).
- Before syncing, an interrupted Git operation is recovered according to the vault-sync recovery policy. Unsafe paths fail closed and are never staged.
- Sync uses 30-second transport timeouts and retries a rejected push through integrate-and-push cycles. It never exposes credentials or raw transport errors.

## Write boundary

The app creates notes in an inbox or a Board, and edits or deletes any note in the registry, through its note use cases. Outside the inbox a note is saved only over the version the editor opened, unless the user saves again after a warning; a file that is not valid UTF-8 is refused, as writing back the decoded text would damage it. For a week of a noteflow a missing file counts as empty: saving creates it, and saving it empty removes it. That check and the write are one step under `GitSyncMutex`, and fail when the `.flow` is gone. A dedicated dated-note use case may also add or remove `✅` in the first H1 to toggle read status; it re-reads the latest file while holding `GitSyncMutex`, preserves every other source character, and triggers the normal full sync after the local write. Vault content that is not a note is read-only in the UI; remote integration may update it during vault sync. Vault sync stages all safe changes and never has a special channel for individual generated files.

## Delivery

- A request is recorded durably **before** any preflight, so a blocked sync stays pending.
- After a note write in the open app the push waits for 30 s without another write, at most 2 minutes. The timer is its own WorkManager work, so it survives the process and never cancels a running sync.
- Leaving the app or losing focus, opening it, the sync button, pull-to-refresh and a restored network push at once. A retry waiting on backoff is replaced, a running sync is joined.
- Network failures retry without limit. Only what the user must fix blocks; an unclassified Git failure blocks after 10 attempts.
- Without a network, after "Force stop" or under aggressive battery management nothing can force a push. The change stays on the device and is retried when Android allows it.

## Locking

`GitSyncMutex` holds two locks, always taken in this order:

- `syncRun`: one sync run, or one change of branch, remote or workspace, at a time.
- `mutex`: the working tree and index. A sync holds it only while committing and integrating, never during fetch or push, so saving a note does not wait for the network.

**Invariant:** every integration (fast-forward or merge) happens in the same `mutex` section that first committed all working-tree changes. A note saved during a network phase is therefore committed before the tree is touched, and at worst ends up in a conflict sidecar.

## Unsaved text

- Leaving the app saves a changed existing note only if the file still holds what the editor opened; otherwise the text is kept as a draft.
- Unsaved editor and new-note text is stored in app-private storage outside the vault, per workspace, and cleared only after a successful save.

## Sync warnings

One silent notification: ten minutes after leaving the app when something of the active repository is still not pushed, or at once when its sync is blocked while the app is in the background. A successful sync removes it.

## Recovery and observability

- A note deleted here but changed on the remote comes back with the remote version, without a sidecar.
- Divergent Markdown changes create conflict sidecars; the canonical file stays remote-authoritative.
- A registry refresh failure after successful Git work is a partial success: local notes remain available and UI shows a warning.
- Persist only the latest sync attempt with a safe error category. Diagnostics may include sanitized host, branch, counts and outcome, never tokens, credential URLs, headers, raw exceptions or absolute paths.
