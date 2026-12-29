package com.eskerra.go.data.board

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.RecentNotesStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.recentNotesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "recent_notes"
)

/** Keeps note ids only, one per line. A list that cannot be written is no reason to fail. */
class DataStoreRecentNotesStore(private val dataStore: DataStore<Preferences>) : RecentNotesStore {

    constructor(context: Context) : this(context.applicationContext.recentNotesDataStore)

    override fun recent(config: WorkspaceConfig, directory: String): Flow<List<NoteId>> =
        dataStore.data.map { it[keyOf(config, directory)].toNoteIds() }.distinctUntilChanged()

    override suspend fun opened(config: WorkspaceConfig, directory: String, noteId: NoteId) {
        val key = keyOf(config, directory)
        try {
            dataStore.edit { stored ->
                stored[key] = (listOf(noteId) + (stored[key].toNoteIds() - noteId))
                    .take(MAX_PER_BOARD)
                    .joinToString("\n") { it.value }
            }
        } catch (_: IOException) {
            return
        }
    }

    suspend fun forget(config: WorkspaceConfig) {
        dataStore.edit { stored ->
            stored.asMap().keys.filter { it.name.startsWith(prefixOf(config)) }
                .forEach { stored.remove(it) }
        }
    }

    private fun String?.toNoteIds(): List<NoteId> =
        orEmpty().split('\n').filter { it.isNotEmpty() }.map(::NoteId)

    /** Names the workspace as set up on this device, so a new one starts without a past. */
    private fun keyOf(config: WorkspaceConfig, directory: String) =
        stringPreferencesKey(prefixOf(config) + directory)

    private fun prefixOf(config: WorkspaceConfig) =
        "${config.relativePath}|${config.setupCompletedAtEpochMs}|"

    companion object {
        const val MAX_PER_BOARD = 50
    }
}
