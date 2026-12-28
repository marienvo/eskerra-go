package com.eskerra.go.data.board

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreRecentNotesStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig("Notes", "vault", null, "main", 1L)

    private fun TestScope.store() = DataStoreRecentNotesStore(
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(temp.root, "recent.preferences_pb")
        }
    )

    @Test
    fun theLastOpenedComesFirstAndOnlyOnce() = runTest {
        val store = store()
        listOf("a", "b", "a").forEach { store.opened(config, "B", NoteId("B/$it.md")) }

        assertEquals(listOf("B/a.md", "B/b.md"), store.ids("B"))
    }

    @Test
    fun boardsAndWorkspacesAreKeptApart() = runTest {
        val store = store()
        store.opened(config, "B", NoteId("B/a.md"))

        assertEquals(emptyList<String>(), store.ids("C"))
        assertEquals(emptyList<String>(), store.ids("B", config.copy(setupCompletedAtEpochMs = 2L)))
    }

    @Test
    fun theOldestDropsOutWhenTheListIsFull() = runTest {
        val store = store()
        val count = DataStoreRecentNotesStore.MAX_PER_BOARD + 1
        repeat(count) { store.opened(config, "B", NoteId("B/$it.md")) }

        val ids = store.ids("B")
        assertEquals(DataStoreRecentNotesStore.MAX_PER_BOARD, ids.size)
        assertEquals("B/${count - 1}.md", ids.first())
        assertEquals("B/1.md", ids.last())
    }

    private suspend fun DataStoreRecentNotesStore.ids(
        directory: String,
        config: WorkspaceConfig = this@DataStoreRecentNotesStoreTest.config
    ) = recent(config, directory).first().map { it.value }
}
