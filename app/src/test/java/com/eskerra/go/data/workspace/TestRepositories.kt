package com.eskerra.go.data.workspace

import com.eskerra.go.core.model.WorkspaceConfig

/** The first repository, and one that was added to it. */
internal val repositoryA =
    WorkspaceConfig("A", WorkspacePaths.DEFAULT_RELATIVE_PATH, "https://example.com/a", "main", 1L)
internal val repositoryB =
    WorkspaceConfig("B", "workspaces/b", "https://example.com/b", "main", 2L)
