package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.TodayHubRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The workspace named in the app header. [hubId] is null when the vault has no `.flow`. */
data class WorkspaceHeader(val hubId: NoteId?, val label: String)

/**
 * Holds the header apart from [TodayHubUiState], whose Loading/Empty/Error phases must not blank
 * it. Null only until the first hub is known; never null again after that.
 */
internal class WorkspaceHeaderState(private val workspaceName: String) {
    private val state = MutableStateFlow<WorkspaceHeader?>(null)
    val flow: StateFlow<WorkspaceHeader?> = state.asStateFlow()

    /** Names [hubId]; an unknown or absent hub leaves the header as it was. */
    fun show(hubs: List<TodayHubRef>, hubId: NoteId?) {
        val hub = hubs.firstOrNull { it.noteId == hubId } ?: return
        state.value = WorkspaceHeader(hub.noteId, hub.folderLabel)
    }

    /** For a completed load that found no hub at all. */
    fun showWorkspace() {
        state.value = WorkspaceHeader(null, workspaceName)
    }
}
