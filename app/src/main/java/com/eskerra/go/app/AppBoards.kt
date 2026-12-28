package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveBoardStore
import com.eskerra.go.core.repository.RecentNotesStore
import com.eskerra.go.core.usecase.CreateBoardNote
import com.eskerra.go.core.usecase.DiscoverBoards
import com.eskerra.go.core.usecase.LoadBoard
import com.eskerra.go.core.usecase.RecordOpenedNote
import java.io.File

/** The Board use cases; provided by the activity. */
data class BoardUseCases(
    val discover: DiscoverBoards,
    val load: LoadBoard,
    val activeStore: ActiveBoardStore,
    val create: CreateBoardNote,
    val recents: RecentNotesStore,
    val recordOpened: RecordOpenedNote
)

val LocalBoardUseCases = staticCompositionLocalOf<BoardUseCases?> { null }

/** The Boards the workspace picker offers. Looked for only after launch has settled. */
@Composable
internal fun rememberBoards(
    config: WorkspaceConfig,
    filesDir: File,
    launchSettled: Boolean,
    refreshSignal: Int
): List<BoardRef> {
    val useCases = LocalBoardUseCases.current
    var boards by remember { mutableStateOf(emptyList<BoardRef>()) }
    LaunchedEffect(useCases, config, launchSettled, refreshSignal) {
        if (useCases == null || !launchSettled) return@LaunchedEffect
        withFrameNanos { }
        useCases.discover(config, filesDir).collect { boards = it }
    }
    return boards
}
