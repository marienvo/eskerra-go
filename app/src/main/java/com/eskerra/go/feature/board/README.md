# feature/board

Shows one Board (a folder with a `.board` marker) as a two-column grid of cards. Read-only.
Behavior and the differences from Studio: `specs/architecture/boards.md`.

- `BoardViewModel.kt` owns the search text and the picked sort, and turns a `Board` into
  `BoardUiState`. It gets its loader as a function bound in `app/AppBoardHome.kt`, which shows the Board as Home while it is the active workspace, because a
  feature may not use `java.io.File` (`ArchitectureLayerRulesTest`).
- `BoardScreen.kt` / `BoardCard.kt` draw it.

A change to `customOrder` alone does not change the note registry. `onRefreshSignal` covers that.

Tests: `./scripts/gradle.sh :app:testDebugUnitTest --tests "com.eskerra.go.feature.board.*"`
