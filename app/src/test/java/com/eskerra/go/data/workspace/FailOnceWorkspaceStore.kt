package com.eskerra.go.data.workspace

import com.eskerra.go.core.model.WorkspaceConfig

/** [WorkspaceStore] that throws on the first save, then delegates to [FakeWorkspaceStore]. */
class FailOnceWorkspaceStore(private val delegate: FakeWorkspaceStore = FakeWorkspaceStore()) :
    WorkspaceStore by delegate {
    private var shouldFailSave = true

    override suspend fun save(config: WorkspaceConfig) {
        if (shouldFailSave) {
            shouldFailSave = false
            throw RuntimeException("metadata save failed")
        }
        delegate.save(config)
    }
}
