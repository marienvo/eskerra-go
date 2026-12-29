package com.eskerra.go.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.eskerra.go.data.git.UnpushedNoteCounter

/** For the active repository only. Runs a while after the app was left, also without a network. */
class SyncAttentionWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val runtime = (applicationContext as? SyncRuntimeProvider)?.syncRuntime
            ?: return Result.failure()
        val config = runtime.workspaceStore.read() ?: return Result.success()
        if (config.remoteUri.isNullOrBlank()) return Result.success()
        val text = attentionText(
            runtime.syncStates.of(config.relativePath).getRecord(),
            UnpushedNoteCounter().count(config, runtime.filesDir)
        )
        if (text != null) SyncAttentionNotifier.show(applicationContext, text)
        return Result.success()
    }
}
