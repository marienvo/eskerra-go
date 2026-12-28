# feature/board

Shows one Board (a folder with a `.board` marker) as a two-column grid of cards, and the cards that
were opened last (Recent) in one column. Behavior and the differences from Studio:
`specs/architecture/boards.md`.

- `BoardViewModel.kt` turns a `Board` into a `BoardUiState` for each screen. Both share one instance,
  owned by Home, so that a tab never waits for cards the other has read. It gets its loader as a function bound in
  `app/AppBoardHome.kt`, because a feature may not use `java.io.File` (`ArchitectureLayerRulesTest`).
- `BoardScreen.kt` / `BoardCard.kt` draw them. The colors are in `ui/theme/BoardNoteColors.kt`.

New notes come from the compose pill, which belongs to the shell (`app/ShellNewNoteInputState.kt`).

A change to `customOrder` alone does not change the note registry. `onRefreshSignal` covers that.

Tests: `./scripts/gradle.sh :app:testDebugUnitTest --tests "com.eskerra.go.feature.board.*"`
