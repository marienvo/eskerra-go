package com.eskerra.go.app

import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.deeplink.DeepLinkContract
import com.eskerra.go.core.deeplink.DeepLinkParseResult
import com.eskerra.go.core.deeplink.DeepLinkRepositoryMatch
import com.eskerra.go.core.deeplink.ResolveDeepLinkRepository
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val DEEP_LINK_SYNC_TIMEOUT_MS = 20_000L

private sealed interface DeepLinkDialogState {
    data object Syncing : DeepLinkDialogState
    data class NotFound(val notePath: String, val canRetrySync: Boolean) : DeepLinkDialogState
}

/** Handles inbound deep links while the app has no ready repository yet. */
@Composable
internal fun DeepLinkNeedsSetupEffect(state: DeepLinkOpenState) {
    val context = LocalContext.current
    val request = state.request
    LaunchedEffect(request) {
        if (!request.isPending) return@LaunchedEffect
        val message = when (DeepLinkContract.parseNoteDeepLink(request.rawUri)) {
            is DeepLinkParseResult.Valid -> "Set up a repository in Eskerra Go first."
            is DeepLinkParseResult.Invalid -> "Invalid Eskerra note link."
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        state.markHandled(request.requestId)
    }
}

/**
 * Resolves and opens an inbound note deep link after launch has settled.
 *
 * Preserves boot performance invariants (no git/network work before [launchSettled]),
 * respects [LeaveGuard] when leaving an editor with unsaved changes, switches repositories
 * when the link targets another configured vault/branch, and triggers at most one on-demand
 * sync if the exact note path is not yet present locally.
 */
@Composable
internal fun DeepLinkOpenEffect(
    state: DeepLinkOpenState,
    ctx: AppNavGraphContext,
    leaveGuard: LeaveGuard
) {
    val config = ctx.currentConfig
    val filesDir = ctx.filesDir
    val launchSettled = ctx.launchSettled
    val loadNoteForReading = ctx.loadNoteForReading
    val appSyncViewModel = ctx.appSyncViewModel
    val noteOpener = ctx.noteOpener
    val context = LocalContext.current
    val repositories = LocalRepositories.current
    val switchRepository = LocalSwitchRepository.current
    val scope = rememberCoroutineScope()
    val resolveRepository = remember { ResolveDeepLinkRepository() }

    val request = state.request
    var dialogState by remember(request.requestId) { mutableStateOf<DeepLinkDialogState?>(null) }
    var retryCounter by remember(request.requestId) { mutableIntStateOf(0) }

    LaunchedEffect(request, launchSettled, config.relativePath, retryCounter) {
        if (!launchSettled || !request.isPending) return@LaunchedEffect
        withFrameNanos { }

        val parsed = when (val result = DeepLinkContract.parseNoteDeepLink(request.rawUri)) {
            is DeepLinkParseResult.Valid -> result.link
            is DeepLinkParseResult.Invalid -> {
                Toast.makeText(context, "Invalid Eskerra note link.", Toast.LENGTH_LONG).show()
                state.markHandled(request.requestId)
                return@LaunchedEffect
            }
        }

        val stored = repositories.stored.first()
        when (val repoMatch = resolveRepository(stored.all, parsed.vaultId)) {
            DeepLinkRepositoryMatch.NotFound -> {
                Toast.makeText(
                    context,
                    "Repository or branch not found on this device.",
                    Toast.LENGTH_LONG
                ).show()
                state.markHandled(request.requestId)
                return@LaunchedEffect
            }

            is DeepLinkRepositoryMatch.Ambiguous -> {
                Toast.makeText(
                    context,
                    "Multiple matching repositories found on this device.",
                    Toast.LENGTH_LONG
                ).show()
                state.markHandled(request.requestId)
                return@LaunchedEffect
            }

            is DeepLinkRepositoryMatch.Matched -> {
                if (repoMatch.config.relativePath != config.relativePath) {
                    leaveGuard.leave {
                        switchRepository(repoMatch.config.relativePath)
                    }
                    return@LaunchedEffect
                }
            }
        }

        val targetId = NoteId(parsed.notePath.value)
        val localResult = loadNoteForReading(config, filesDir, targetId)
        if (localResult.isSuccess) {
            dialogState = null
            leaveGuard.leave { noteOpener.open(scope, targetId) }
            state.markHandled(request.requestId)
            return@LaunchedEffect
        }

        val error = (localResult.exceptionOrNull() as? NoteContentException)?.error
        if (error != NoteContentError.NotFound) {
            dialogState = null
            Toast.makeText(context, "Could not open this note.", Toast.LENGTH_LONG).show()
            state.markHandled(request.requestId)
            return@LaunchedEffect
        }

        if (config.remoteUri.isNullOrBlank()) {
            dialogState = DeepLinkDialogState.NotFound(
                notePath = parsed.notePath.value,
                canRetrySync = false
            )
            return@LaunchedEffect
        }

        dialogState = DeepLinkDialogState.Syncing
        var requestedGeneration: Long? = null
        repositories.coordinator.requestNow { generation ->
            requestedGeneration = generation
        }
        val targetGeneration = requestedGeneration
        if (targetGeneration != null) {
            withTimeoutOrNull(DEEP_LINK_SYNC_TIMEOUT_MS) {
                appSyncViewModel.durableSyncRecord.first { record ->
                    record.completedGeneration >= targetGeneration ||
                        record.status is DurableSyncStatus.Blocked ||
                        record.status is DurableSyncStatus.Retrying
                }
            }
        }

        val afterSync = loadNoteForReading(config, filesDir, targetId)
        if (afterSync.isSuccess) {
            dialogState = null
            leaveGuard.leave { noteOpener.open(scope, targetId) }
            state.markHandled(request.requestId)
        } else {
            dialogState = DeepLinkDialogState.NotFound(
                notePath = parsed.notePath.value,
                canRetrySync = true
            )
        }
    }

    when (val dialog = dialogState) {
        DeepLinkDialogState.Syncing -> AlertDialog(
            onDismissRequest = {
                dialogState = null
                state.markHandled(request.requestId)
            },
            title = { Text("Syncing note…") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Checking the remote repository for this note.")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialogState = null
                        state.markHandled(request.requestId)
                    }
                ) {
                    Text("Cancel")
                }
            }
        )

        is DeepLinkDialogState.NotFound -> AlertDialog(
            onDismissRequest = {
                dialogState = null
                state.markHandled(request.requestId)
            },
            title = { Text("Note not found") },
            text = {
                Text(
                    if (dialog.canRetrySync) {
                        "Could not find \"${dialog.notePath}\" in this repository. " +
                            "Make sure Eskerra Studio has synced your changes."
                    } else {
                        "Could not find \"${dialog.notePath}\" in this repository."
                    }
                )
            },
            confirmButton = {
                if (dialog.canRetrySync) {
                    TextButton(onClick = { retryCounter += 1 }) {
                        Text("Try again")
                    }
                } else {
                    TextButton(
                        onClick = {
                            dialogState = null
                            state.markHandled(request.requestId)
                        }
                    ) {
                        Text("Close")
                    }
                }
            },
            dismissButton = if (dialog.canRetrySync) {
                {
                    TextButton(
                        onClick = {
                            dialogState = null
                            state.markHandled(request.requestId)
                        }
                    ) {
                        Text("Close")
                    }
                }
            } else {
                null
            }
        )

        null -> Unit
    }
}
