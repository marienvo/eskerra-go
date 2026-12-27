package com.eskerra.go.core.workspace

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.TodayHubRef

/** Something the title bar can switch to: a Noteflow, or a Board. */
sealed interface WorkspaceRef {
    /** [noteId] is null for Home in a vault without a `.flow`. */
    data class Noteflow(val noteId: NoteId?) : WorkspaceRef

    data class Board(val board: BoardRef) : WorkspaceRef
}

data class WorkspaceEntry(val ref: WorkspaceRef, val label: String)

/** The order of the workspaces: Noteflows first, then Boards. */
object WorkspaceOrder {
    /**
     * [active] is listed also when [hubs] or [boards] do not know it yet, as right after a start.
     */
    fun entries(
        hubs: List<TodayHubRef>,
        boards: List<BoardRef>,
        active: WorkspaceEntry?
    ): List<WorkspaceEntry> {
        val noteflows = hubs.map {
            WorkspaceEntry(WorkspaceRef.Noteflow(it.noteId), it.folderLabel)
        }
        val boardEntries = boards.map { WorkspaceEntry(WorkspaceRef.Board(it), it.name) }
        val known = noteflows + boardEntries
        if (active == null || known.any { it.ref == active.ref }) return known
        return when (active.ref) {
            is WorkspaceRef.Noteflow -> noteflows + active + boardEntries
            is WorkspaceRef.Board -> known + active
        }
    }

    /** The entry [step] places from [active]; null past either end. */
    fun neighbour(
        entries: List<WorkspaceEntry>,
        active: WorkspaceRef?,
        step: Int
    ): WorkspaceEntry? {
        val index = entries.indexOfFirst { it.ref == active }
        if (index < 0) return null
        return entries.getOrNull(index + step)
    }
}
