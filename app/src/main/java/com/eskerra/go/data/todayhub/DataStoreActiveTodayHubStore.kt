package com.eskerra.go.data.todayhub

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eskerra.go.core.repository.ActiveBoardStore
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.data.workspace.WorkspacePaths
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.todayHubDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "today_hub"
)

/**
 * Preferences DataStore-backed [ActiveTodayHubStore] and [ActiveBoardStore]. Stores only the active
 * hub note id and the directory of an open Board (both non-secret), of one repository.
 */
class DataStoreActiveTodayHubStore(
    private val dataStore: DataStore<Preferences>,
    relativePath: String = WorkspacePaths.DEFAULT_RELATIVE_PATH
) : ActiveTodayHubStore,
    ActiveBoardStore {

    private val activeHubNoteId =
        stringPreferencesKey(WorkspacePaths.scopedKey("active_today_hub_note_id", relativePath))
    private val activeBoard =
        stringPreferencesKey(WorkspacePaths.scopedKey("active_board_directory", relativePath))

    constructor(context: Context, relativePath: String = WorkspacePaths.DEFAULT_RELATIVE_PATH) :
        this(context.applicationContext.todayHubDataStore, relativePath)

    suspend fun forget() {
        dataStore.edit {
            it.remove(activeHubNoteId)
            it.remove(activeBoard)
        }
    }

    override suspend fun read(): String? = dataStore.data.map { it[activeHubNoteId] }.first()

    override suspend fun save(noteId: String) {
        dataStore.edit { it[activeHubNoteId] = noteId }
    }

    override suspend fun readBoard(): String? = dataStore.data.map { it[activeBoard] }.first()

    override suspend fun saveBoard(directory: String?) {
        dataStore.edit {
            if (directory == null) it.remove(activeBoard) else it[activeBoard] = directory
        }
    }
}
