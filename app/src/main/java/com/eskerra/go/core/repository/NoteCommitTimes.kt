package com.eskerra.go.core.repository

import java.io.File

/** Reads from version history when notes last changed. */
interface NoteCommitTimes {
    /**
     * Commit time per workspace-relative path in [paths]. A path whose file differs from the last
     * commit, or has none, is left out.
     */
    fun lastCommitted(workspaceDir: File, paths: Set<String>): Map<String, Long>
}
