package com.eskerra.go.data.sync

import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.completed
import com.eskerra.go.core.model.requested
import com.eskerra.go.core.model.withStatus
import com.eskerra.go.core.repository.SyncStateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeSyncStateRepository(initialRecord: DurableSyncRecord = DurableSyncRecord()) :
    SyncStateRepository {

    private val _record = MutableStateFlow(initialRecord)
    override val record: Flow<DurableSyncRecord> = _record.asStateFlow()

    override suspend fun getRecord(): DurableSyncRecord = _record.value

    override suspend fun markGenerationRequested(nowEpochMs: Long, delayMs: Long): Long {
        _record.update { it.requested(nowEpochMs, delayMs) }
        return _record.value.requestedGeneration
    }

    override suspend fun markGenerationCompleted(
        snapshot: Long,
        completedAtEpochMs: Long,
        confirmed: Boolean
    ) {
        _record.update { it.completed(snapshot, completedAtEpochMs, confirmed) }
    }

    override suspend fun updateStatus(status: DurableSyncStatus) {
        _record.update { it.withStatus(status) }
    }

    override suspend fun updateRunningStep(step: String) {
        _record.update { current ->
            val running = current.status as? DurableSyncStatus.Running
            if (running != null) {
                current.copy(
                    status = DurableSyncStatus.Running(
                        step = step,
                        startedAtEpochMs = running.startedAtEpochMs
                    )
                )
            } else {
                current
            }
        }
    }

    override suspend fun reconcileOrphanedRunning(hasActiveWorker: Boolean) {
        _record.update { current ->
            if (current.status is DurableSyncStatus.Running && !hasActiveWorker) {
                current.copy(status = DurableSyncStatus.Pending)
            } else {
                current
            }
        }
    }
}
