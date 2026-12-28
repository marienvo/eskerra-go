package com.eskerra.go.core.usecase

import com.eskerra.go.core.inbox.InboxNotePath
import com.eskerra.go.core.model.CreateInboxNoteResult
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteWriteRepository
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import java.io.File

/** Creates a new inbox markdown note from compose draft text, and adds it to the registry. */
class CreateInboxNote(
    writeRepository: NoteWriteRepository,
    registryCache: NoteRegistryCachePort,
    maxCollisionAttempts: Int = 100
) {
    private val writeNewNote = WriteNewNote(writeRepository, registryCache, maxCollisionAttempts)

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        draft: String,
        hubFolder: String = ""
    ): Result<CreateInboxNoteResult> = writeNewNote(
        config,
        filesDir,
        draft,
        prefix = InboxNotePath.inboxPrefixFor(hubFolder),
        isInbox = true
    )

    /** Creates notes in the inbox of whichever noteflow is active by then. */
    fun inActiveNoteflow(
        config: WorkspaceConfig,
        filesDir: File,
        activeTodayHubStore: ActiveTodayHubStore? = null
    ): suspend (draft: String) -> Result<CreateInboxNoteResult> = { draft ->
        val hubFolder = activeTodayHubStore?.read()?.let(TodayHubDiscovery::directoryOf)
        invoke(config, filesDir, draft, hubFolder.orEmpty())
    }
}
