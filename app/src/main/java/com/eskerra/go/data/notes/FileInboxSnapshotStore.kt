package com.eskerra.go.data.notes

import com.eskerra.go.core.model.GateFingerprint
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.InboxSnapshotStore
import com.eskerra.go.data.workspace.GateFingerprintComputer
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** File-backed inbox snapshot cache for stale-while-revalidate cold start. */
class FileInboxSnapshotStore : InboxSnapshotStore {

    override suspend fun read(config: WorkspaceConfig, filesDir: File): List<NoteSummary>? =
        withContext(Dispatchers.IO) {
            val snapshotFile = snapshotFile(config, filesDir)
            if (!snapshotFile.isFile) {
                return@withContext null
            }
            runCatching {
                InboxSnapshotCodec.decode(
                    raw = snapshotFile.readText(),
                    expectedFingerprint = GateFingerprintComputer.compute(config, filesDir)
                )
            }.getOrNull()
        }

    override suspend fun save(
        config: WorkspaceConfig,
        filesDir: File,
        summaries: List<NoteSummary>
    ) = withContext(Dispatchers.IO) {
        val snapshotFile = snapshotFile(config, filesDir)
        snapshotFile.parentFile?.mkdirs()
        snapshotFile.writeText(
            InboxSnapshotCodec.encode(
                fingerprint = GateFingerprintComputer.compute(config, filesDir),
                savedAtEpochMs = System.currentTimeMillis(),
                summaries = summaries
            )
        )
    }

    override suspend fun clear(config: WorkspaceConfig, filesDir: File) {
        withContext(Dispatchers.IO) {
            val snapshotFile = snapshotFile(config, filesDir)
            if (!snapshotFile.isFile) {
                return@withContext
            }
            val expected = GateFingerprintComputer.compute(config, filesDir)
            val matches = runCatching {
                InboxSnapshotCodec.readFingerprint(snapshotFile.readText()) == expected
            }.getOrDefault(false)
            if (matches) {
                snapshotFile.delete()
            }
        }
    }

    private fun snapshotFile(config: WorkspaceConfig, filesDir: File): File = File(
        WorkspacePaths.snapshotDirectory(filesDir, config.relativePath),
        SNAPSHOT_FILE_NAME
    )

    companion object {
        private const val SNAPSHOT_FILE_NAME = "inbox_snapshot.json"
    }
}

/** Minimal JSON codec without Android-only org.json for JVM-friendly tests. */
internal object InboxSnapshotCodec {

    private const val SUMMARIES_ARRAY_KEY = "summaries"

    fun encode(
        fingerprint: GateFingerprint,
        savedAtEpochMs: Long,
        summaries: List<NoteSummary>
    ): String = SnapshotNoteJsonCodec.encodeEnvelope(
        fingerprint = fingerprint,
        savedAtEpochMs = savedAtEpochMs,
        notesArrayKey = SUMMARIES_ARRAY_KEY,
        notes = summaries
    )

    fun readFingerprint(raw: String): GateFingerprint = SnapshotNoteJsonCodec.readFingerprint(raw)

    fun decode(raw: String, expectedFingerprint: GateFingerprint): List<NoteSummary> =
        SnapshotNoteJsonCodec.decodeNotesArray(
            raw = raw,
            expectedFingerprint = expectedFingerprint,
            notesArrayKey = SUMMARIES_ARRAY_KEY
        )
}
