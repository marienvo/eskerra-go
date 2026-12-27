# feature/workspace

Which workspace Home shows: the active Noteflow, or a Board.

- `ActiveWorkspaceViewModel.kt` owns that choice. Which Noteflow is active stays with
  `TodayHubViewModel`; the order of the workspaces is in `core/workspace`.
- The title bar that switches is `app/ShellWorkspaceTitle.kt`, wired in `app/AppWorkspace.kt`.

Tests: `./scripts/gradle.sh :app:testDebugUnitTest --tests "com.eskerra.go.feature.workspace.*"`
