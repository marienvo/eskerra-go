package com.eskerra.go.feature.repositories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.ShellEdgeScrimReveal
import com.eskerra.go.app.shellScrollContentPadding
import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.workspace.RemoteUriDisplay
import com.eskerra.go.ui.PageTitle

/** Every repository on this device. A tap makes one the active one. */
@Composable
fun RepositoriesScreen(
    repositories: List<RepositoryStatus>,
    state: RepositoriesUiState,
    syncLine: (SyncSituation) -> String,
    onSwitch: (WorkspaceConfig) -> Unit,
    onAdd: () -> Unit,
    onAskToRemove: (WorkspaceConfig) -> Unit,
    onConfirmRemove: () -> Unit,
    onDismissRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    ShellEdgeScrimReveal(scrollState)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(shellScrollContentPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PageTitle(text = "Repositories", modifier = Modifier.padding(top = 13.dp))
        Text(
            "Tap a repository to switch to it. All of them are synced; only the active one " +
                "sends notifications.",
            style = MaterialTheme.typography.bodyMedium
        )
        repositories.forEach { status ->
            RepositoryRow(
                status = status,
                line = if (state.removing == status.config.relativePath) {
                    "Removing…"
                } else {
                    syncLine(status.situation)
                },
                enabled = state.removing == null,
                onSwitch = { onSwitch(status.config) },
                onRemove = { onAskToRemove(status.config) }
            )
        }
        state.errorMessage?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        OutlinedButton(onClick = onAdd, enabled = state.removing == null) {
            Text("Add repository")
        }
    }
    state.confirming?.let { config ->
        RemoveDialog(config, state.loss, onConfirmRemove, onDismissRemove)
    }
}

@Composable
private fun RepositoryRow(
    status: RepositoryStatus,
    line: String,
    enabled: Boolean,
    onSwitch: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        onClick = onSwitch,
        enabled = enabled && !status.active,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { selected = status.active },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(status.config.name, style = MaterialTheme.typography.titleSmall)
                val details = listOfNotNull(
                    RemoteUriDisplay.sanitize(status.config.remoteUri),
                    line
                )
                details.forEach {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (status.active) {
                Icon(
                    Icons.Outlined.Check,
                    contentDescription = "Active",
                    modifier = Modifier.padding(12.dp)
                )
            } else {
                IconButton(onClick = onRemove, enabled = enabled) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Remove ${status.config.name}"
                    )
                }
            }
        }
    }
}

@Composable
private fun RemoveDialog(
    config: WorkspaceConfig,
    loss: RemovalLoss,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove \"${config.name}\" from this device?") },
        text = { Text(removalText(loss)) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = loss != RemovalLoss.Counting) {
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

internal fun removalText(loss: RemovalLoss): String = when (loss) {
    RemovalLoss.Counting -> "Checking for notes that are not pushed yet…"
    RemovalLoss.Everything ->
        "This repository has no remote. All its notes will be lost, with no copy elsewhere."
    RemovalLoss.Unknown ->
        "Could not check whether every note is pushed. Notes that are not will be lost. " +
            REMOTE_STAYS
    is RemovalLoss.Notes -> when (loss.count) {
        0 -> "Every note is pushed. $REMOTE_STAYS"
        1 -> "1 note is not pushed and will be lost. $REMOTE_STAYS"
        else -> "${loss.count} notes are not pushed and will be lost. $REMOTE_STAYS"
    }
}

private const val REMOTE_STAYS = "The remote repository stays as it is."
