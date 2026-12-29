package com.eskerra.go.core.repository

import com.eskerra.go.core.model.LastSyncStatus

/** Persists the latest sync attempt of each repository (non-secret fields only). */
interface LastSyncStatusStore {
    suspend fun readLastSyncStatus(relativePath: String): LastSyncStatus?

    suspend fun saveLastSyncStatus(relativePath: String, status: LastSyncStatus)
}
