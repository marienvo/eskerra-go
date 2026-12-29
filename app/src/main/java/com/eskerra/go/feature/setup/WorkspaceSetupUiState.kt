package com.eskerra.go.feature.setup

import com.eskerra.go.data.workspace.WorkspaceSetupMode

/** What the form is used for, in words. */
enum class WorkspaceSetupPurpose(val title: String, val explanation: String) {
    First("Set up repository", "Your notes are kept in a Git repository on this device."),
    Add(
        "Add repository",
        "It is kept on this device and synced with the others. Switch to it under Repositories."
    )
}

data class WorkspaceSetupUiState(
    val mode: WorkspaceSetupMode = WorkspaceSetupMode.InitializeLocal,
    val name: String = "",
    val branch: String = "main",
    val remoteUri: String = "",
    val credential: String = "",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val recoveryMessage: String? = null
)
