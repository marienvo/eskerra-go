package com.eskerra.go.data.search

import android.content.Context
import androidx.sqlite.SQLiteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.SearchOutcome
import com.eskerra.go.core.repository.VaultSearchRepository
import com.eskerra.go.core.search.Fts5Query
import com.eskerra.go.core.search.SearchCandidate
import com.eskerra.go.core.search.SearchRanker
import com.eskerra.go.core.search.VaultNameRelevance
import com.eskerra.go.core.search.VaultNoteName
import com.eskerra.go.core.search.VaultSearchException
import com.eskerra.go.core.search.VaultSearchIndexStatus
import com.eskerra.go.core.search.compareVaultSearchNotes
import com.eskerra.go.core.search.rankedNoteToResult
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SqliteVaultSearchRepository(private val appContext: Context) : VaultSearchRepository {

    private val mutex = Mutex()
    private var openHelper: VaultSearchDatabase? = null
    private var openWorkspaceKey: String? = null

    override suspend fun status(config: WorkspaceConfig, filesDir: File): VaultSearchIndexStatus =
        withContext(Dispatchers.IO) {
            runCatching {
                mutex.withLock {
                    val db = openDatabase(config, filesDir) ?: return@withContext emptyStatus()
                    VaultSearchIndexer.readStatus(db.ensureOpen())
                }
            }.getOrElse { emptyStatus() }
        }

    override suspend fun maintain(config: WorkspaceConfig, filesDir: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                mutex.withLock {
                    runMaintainLocked(config, filesDir)
                }
            }.recoverCatching { error ->
                val mapped = VaultSearchSqliteErrorMapper.map(error)
                if (mapped.error.canRetry()) {
                    mutex.withLock {
                        repairLocked(config, filesDir)
                    }
                } else {
                    throw mapped
                }
            }.mapFailure()
        }

    override suspend fun touchPaths(
        config: WorkspaceConfig,
        filesDir: File,
        paths: List<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (paths.isEmpty()) return@runCatching
            mutex.withLock {
                val workspace = resolveWorkspace(config, filesDir).getOrThrow()
                val helper = openDatabase(config, filesDir) ?: return@runCatching
                VaultSearchIndexer.touchPaths(workspace, helper.ensureOpen(), paths)
            }
        }.mapFailure()
    }

    override suspend fun search(
        config: WorkspaceConfig,
        filesDir: File,
        query: String,
        searchId: Long
    ): Result<SearchOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            val tokens = Fts5Query.tokenizeQuery(trimmed)
            val matchExpr = Fts5Query.buildSafeMatch(tokens)
                ?: return@runCatching SearchOutcome(
                    searchId = searchId,
                    vaultInstanceId = "",
                    notes = emptyList(),
                    status = emptyStatus()
                )
            mutex.withLock {
                val helper = openDatabase(config, filesDir)
                    ?: return@runCatching SearchOutcome(searchId, "", emptyList(), emptyStatus())
                val db = helper.ensureOpen()
                val status = VaultSearchIndexer.readStatus(db)
                val notes = queryCandidates(db, matchExpr, trimmed, tokens)
                    .map { SearchRanker.rank(it, trimmed, tokens) }
                    .map(::rankedNoteToResult)
                    .sortedWith(::compareVaultSearchNotes)
                SearchOutcome(
                    searchId = searchId,
                    vaultInstanceId = status.vaultInstanceId,
                    notes = notes,
                    status = status
                )
            }
        }.mapFailure()
    }

    override suspend fun repairIndex(config: WorkspaceConfig, filesDir: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                mutex.withLock {
                    repairLocked(config, filesDir)
                }
            }.mapFailure()
        }

    /** Deletes the index of a repository that is being removed. */
    suspend fun forget(config: WorkspaceConfig, filesDir: File) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val workspace = WorkspacePaths.resolve(filesDir, config.relativePath).getOrThrow()
            if (openWorkspaceKey == workspace.canonicalPath) closeHelper()
            deleteIndexDatabaseFiles(VaultSearchPathHasher.indexDatabaseFile(filesDir, workspace))
        }
    }

    private fun runMaintainLocked(config: WorkspaceConfig, filesDir: File) {
        val workspace = resolveWorkspace(config, filesDir).getOrThrow()
        val helper = openDatabase(config, filesDir)
            ?: throw VaultSearchException(
                com.eskerra.go.core.search.VaultSearchError.IndexOpenFailed
            )
        val baseHash = VaultSearchPathHasher.sha1Hex(workspace.canonicalPath)
        VaultSearchIndexer.maintain(workspace, helper.ensureOpen(), baseHash)
    }

    private fun repairLocked(config: WorkspaceConfig, filesDir: File) {
        val workspace = resolveWorkspace(config, filesDir).getOrThrow()
        closeHelper()
        val dbFile = VaultSearchPathHasher.indexDatabaseFile(filesDir, workspace)
        deleteIndexDatabaseFiles(dbFile)
        dbFile.parentFile?.mkdirs()
        openDatabase(config, filesDir)
            ?: throw VaultSearchException(
                com.eskerra.go.core.search.VaultSearchError.IndexOpenFailed
            )
        runMaintainLocked(config, filesDir)
    }

    private fun queryCandidates(
        db: VaultSearchSqlSession,
        matchExpr: String,
        query: String,
        tokens: List<String>
    ): List<SearchCandidate> {
        val names = readNames(db)
        val relevance = HashMap(VaultNameRelevance.score(names, tokens))
        readTextRelevance(db, matchExpr).forEach { (rowId, score) ->
            relevance.merge(rowId, score, Float::plus)
        }
        val shortlist = SearchRanker.shortlist(names, relevance, query, tokens, RESULT_LIMIT)
        return readCandidates(db, shortlist, names.associateBy { it.rowId }, relevance)
    }

    private fun readNames(db: VaultSearchSqlSession): List<VaultNoteName> =
        db.rawQuery("SELECT fts_rowid, rel_path, filename FROM note_meta", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        VaultNoteName(
                            rowId = cursor.getLong(0),
                            relPath = cursor.getString(1),
                            filename = cursor.getString(2)
                        )
                    )
                }
            }
        }

    /**
     * Relevance of the H1 and body for every full-text hit. The path and file name weigh nothing
     * here because [VaultNameRelevance] scores them. SQLite returns better matches as lower,
     * negative numbers, hence the sign flip.
     */
    private fun readTextRelevance(db: VaultSearchSqlSession, matchExpr: String): Map<Long, Float> =
        db.rawQuery(
            """
            SELECT rowid, -bm25(vault_search_notes, 0.0, 0.0, 1.0, 0.0, 1.0)
            FROM vault_search_notes
            WHERE vault_search_notes MATCH ?
            """.trimIndent(),
            arrayOf(matchExpr)
        ).use { cursor ->
            buildMap {
                while (cursor.moveToNext()) put(cursor.getLong(0), cursor.getFloat(1))
            }
        }

    private fun readCandidates(
        db: VaultSearchSqlSession,
        rowIds: List<Long>,
        names: Map<Long, VaultNoteName>,
        relevance: Map<Long, Float>
    ): List<SearchCandidate> {
        if (rowIds.isEmpty()) return emptyList()
        return db.rawQuery(
            """
            SELECT rowid, uri, title, body
            FROM vault_search_notes
            WHERE rowid IN (${rowIds.joinToString()})
            """.trimIndent(),
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val rowId = cursor.getLong(0)
                    add(
                        SearchCandidate(
                            uri = cursor.getString(1),
                            name = names.getValue(rowId),
                            title = cursor.getString(2),
                            body = cursor.getString(3),
                            relevance = relevance.getValue(rowId)
                        )
                    )
                }
            }
        }
    }

    private fun openDatabase(config: WorkspaceConfig, filesDir: File): VaultSearchDatabase? {
        val workspace = resolveWorkspace(config, filesDir).getOrNull() ?: return null
        val key = workspace.canonicalPath
        if (openHelper != null && openWorkspaceKey == key) {
            return openHelper
        }
        closeHelper()
        val dbFile = VaultSearchPathHasher.indexDatabaseFile(filesDir, workspace)
        dbFile.parentFile?.mkdirs()
        return try {
            val helper = VaultSearchDatabase(appContext, dbFile)
            helper.ensureOpen()
            openHelper = helper
            openWorkspaceKey = key
            helper
        } catch (error: SQLiteException) {
            throw VaultSearchSqliteErrorMapper.map(error)
        }
    }

    private fun closeHelper() {
        openHelper?.close()
        openHelper = null
        openWorkspaceKey = null
    }

    private fun deleteIndexDatabaseFiles(dbFile: File) {
        listOf(dbFile, File(dbFile.path + "-wal"), File(dbFile.path + "-shm")).forEach { file ->
            if (file.exists() && !file.delete()) {
                throw VaultSearchException(
                    com.eskerra.go.core.search.VaultSearchError.IndexOpenFailed
                )
            }
        }
    }

    private fun resolveWorkspace(config: WorkspaceConfig, filesDir: File): Result<File> {
        val workspaceResult = WorkspacePaths.resolve(filesDir, config.relativePath)
        if (workspaceResult.isFailure) return workspaceResult
        val workspaceDir = workspaceResult.getOrThrow()
        if (!workspaceDir.isDirectory) {
            return Result.failure(
                VaultSearchException(
                    com.eskerra.go.core.search.VaultSearchError.WorkspaceUnavailable
                )
            )
        }
        return Result.success(workspaceDir)
    }

    private fun emptyStatus() = VaultSearchIndexStatus(
        vaultInstanceId = "",
        indexReady = false,
        bodiesIndexReady = false,
        indexedNotes = 0
    )

    private fun <T> Result<T>.mapFailure(): Result<T> = recoverCatching { error ->
        throw VaultSearchSqliteErrorMapper.map(error)
    }

    companion object {
        /** Studio's result limit. */
        private const val RESULT_LIMIT = 200
    }
}
