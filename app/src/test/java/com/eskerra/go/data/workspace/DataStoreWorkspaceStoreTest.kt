package com.eskerra.go.data.workspace

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.eskerra.go.core.model.LastSyncStatus
import com.eskerra.go.core.model.SyncAttemptOutcome
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreWorkspaceStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val scope = TestScope()
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope.backgroundScope) {
            File(temp.root, "store.preferences_pb")
        }
    }
    private val store by lazy { DataStoreWorkspaceStore(dataStore) }

    @Test
    fun aRepositoryOfAnOlderVersionStaysTheActiveOne() = scope.runTest {
        dataStore.edit {
            it[stringPreferencesKey("workspace_name")] = "Old"
            it[stringPreferencesKey("workspace_relative_path")] = "workspace"
            it[stringPreferencesKey("workspace_remote_uri")] = "https://example.com/old"
            it[stringPreferencesKey("workspace_branch")] = "main"
            it[longPreferencesKey("workspace_setup_completed_at")] = 7L
            it[longPreferencesKey("last_sync_attempt_at")] = 8L
            it[stringPreferencesKey("last_sync_outcome")] = "Success"
        }
        val old = WorkspaceConfig("Old", "workspace", "https://example.com/old", "main", 7L)

        assertEquals(old, store.read())
        assertEquals(8L, store.readLastSyncStatus("workspace")?.attemptedAtEpochMs)

        store.save(repositoryB)

        assertEquals(StoredRepositories(listOf(old, repositoryB), "workspace"), store.readAll())
        val left = dataStore.data.first().asMap().keys.map { it.name }
        assertTrue(left.none { it.startsWith("workspace_") })
    }

    @Test
    fun savingAnotherRepositoryLeavesTheActiveOneAlone() = scope.runTest {
        store.save(repositoryA)
        store.save(repositoryB)
        val renamed = repositoryB.copy(branch = "trunk")
        store.save(renamed)

        assertEquals(repositoryA, store.read())
        assertEquals(listOf(repositoryA, renamed), store.readAll().all)

        store.setActive(repositoryB.relativePath)
        assertEquals(renamed, store.read())
        assertEquals(listOf(renamed, repositoryA), store.readAll().activeFirst)
    }

    @Test
    fun theActiveRepositoryCannotBeRemoved() = scope.runTest {
        store.save(repositoryA)
        store.save(repositoryB)

        assertTrue(runCatching { store.remove(repositoryA.relativePath) }.isFailure)
        assertEquals(2, store.readAll().all.size)
    }

    @Test
    fun removingForgetsTheSyncOfThatRepositoryOnly() = scope.runTest {
        store.save(repositoryA)
        store.save(repositoryB)
        val status = LastSyncStatus(5L, SyncAttemptOutcome.Failed, "x")
        store.saveLastSyncStatus(repositoryA.relativePath, status)
        store.saveLastSyncStatus(repositoryB.relativePath, status)

        store.remove(repositoryB.relativePath)

        assertEquals(listOf(repositoryA), store.readAll().all)
        assertEquals(status, store.readLastSyncStatus(repositoryA.relativePath))
        assertNull(store.readLastSyncStatus(repositoryB.relativePath))
    }

    @Test
    fun onlyAKnownRepositoryCanBecomeActive() = scope.runTest {
        store.save(repositoryA)

        assertTrue(runCatching { store.setActive("workspaces/gone") }.isFailure)
        assertEquals(repositoryA, store.read())
    }
}
