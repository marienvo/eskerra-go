package com.eskerra.go.core.repository

import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File

/** Writes UTF-8 markdown for notes in the configured workspace. */
interface NoteWriteRepository {
    /** Immediate sibling names for [notePath], including directories, used for portable allocation. */
    suspend fun listSiblingNames(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath
    ): Result<Set<String>>

    suspend fun write(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        markdown: String
    ): Result<Unit>

    /**
     * Writes only when the file still holds [expected], checked and written as one step.
     * Returns `false`, changing nothing, when it does not.
     * Fails when the file is not valid UTF-8, as [expected] is then not all that it holds.
     */
    suspend fun writeIfUnchanged(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        expected: String,
        markdown: String
    ): Result<Boolean> = Result.failure(UnsupportedOperationException())

    /**
     * Writes a week of a noteflow, or removes its file when [markdown] is empty, checked and done
     * as one step. A week without a file counts as empty. Returns `false`, changing nothing, when
     * the week does not hold [expected]. Fails when the noteflow itself is gone.
     */
    suspend fun replaceWeek(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        expected: String,
        markdown: String
    ): Result<Boolean> = Result.failure(UnsupportedOperationException())

    suspend fun exists(config: WorkspaceConfig, filesDir: File, notePath: NotePath): Result<Boolean>

    suspend fun delete(config: WorkspaceConfig, filesDir: File, notePath: NotePath): Result<Unit>

    /** Renames a note without changing its bytes. Fails rather than replace an existing [to]. */
    suspend fun move(
        config: WorkspaceConfig,
        filesDir: File,
        from: NotePath,
        to: NotePath
    ): Result<Unit>
}
