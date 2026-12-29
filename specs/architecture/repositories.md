# Repositories

The app can hold several Git repositories, all of them fully on the device. One is **active**. In the UI it is always "repository"; the code keeps the older names `Workspace*`, and "workspace" in the UI means a noteflow or a Board.

## Product rules

- **More → Repositories** lists them, with the sync state of each. A tap makes one active; that is a setting and survives a restart. Adding one does not make it active.
- Home, inbox, search, shares, reminders, notifications and *Sync settings* are about the active repository only.
- **Every sync request is for all repositories with a remote**, whoever makes it (button, note write, boot, foreground return, network, periodic job). The active one goes first.
- A sync problem of another repository shows in the app only: in the dot on More (the worst of all), on the Repositories tile and in its row. Android notifications about sync are for the active one.
- Device name, the notification switch and the reminder time are per device, not per repository.
- After a switch the first notification scan is silent: it only sets the baseline, so nothing is announced that happened meanwhile. Daily repetition of existing dated notes therefore starts the day after.
- The active repository cannot be removed. Removing another asks first, and tells how many notes are not pushed, that this is unknown, or that there is no remote at all. The remote is never touched.

## Identity and storage

A repository is identified by `WorkspaceConfig.relativePath`. The first one lives in `workspace/`, added ones in `workspaces/<uuid>/`; a path is never used again.

Whatever is stored about one repository is keyed by that path through `WorkspacePaths.scopedKey` or `WorkspacePaths.snapshotDirectory`. For the first repository these return the names from before there was more than one, so an upgrade migrates nothing. New per-repository state must use them too, and must be added to `forgetSteps` in [RepositoriesCompositionRoot.kt](app/src/main/java/com/eskerra/go/RepositoriesCompositionRoot.kt).

The fallback for shared vault settings must stay per repository: it can hold R2 credentials, and a save writes what it finds to the settings file inside the repository, which is pushed.

## Sync

- Each repository has its own durable sync record (`RepositorySyncStates`), so one that is blocked does not stop another.
- One WorkManager run syncs them one after the other. It retries when at least one had a transient failure, and then leaves out those that are synced or blocked. It fails only when all failed, because a failed run also drops the work queued behind it.
- `GitSyncMutex` stays process-wide; see [Locking](sync-hardening-and-recovery.md#locking).
- Syncing an inactive repository never touches the note registry, the content cache or notifications.

## Switching

`SwitchRepository` holds `mutex`, never `syncRun`, so it does not wait for the network. In that section it stores the choice, gives `NoteRegistryCache` its new owner and withdraws alarm, queue and visible notifications of the previous repository. Scans, local changes and notifications are handled under the same lock, and check there which repository is active. A registry scan that ends after the switch is not published, because the cache compares its owner.

It runs in `AppGateViewModel`, which outlives every screen: what is stored and what is on display may not become two different repositories. The whole app below the gate is rebuilt, with ViewModels of its own (`RepositoryScope`). A config update that arrives late from the previous repository is ignored.

## Adding and removing

- A clone goes to a directory that is not registered yet and takes no Git lock; only registering does. A long clone therefore never holds up saving a note. Directories that an interrupted clone or removal left behind are deleted before the next add.
- Removing takes both locks and unregisters first, so what remains after an interruption is never half a repository.
- When the files of the active repository are damaged, the setup screen also offers the other repositories.
