package com.eskerra.go.data.r2

import com.eskerra.go.core.model.BinaryManifestEntry
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class BinaryManifestDocument(val entries: List<BinaryManifestEntry> = emptyList())

/**
 * Persists the binaries download manifest of each repository as JSON (kept **outside**
 * the vault working tree, in app-private storage). A missing or corrupt file reads as
 * an empty manifest.
 */
class BinaryManifestStore(private val filesDir: File) {

    fun read(workspaceRoot: File): List<BinaryManifestEntry> {
        val manifestFile = manifestFile(workspaceRoot)
        if (!manifestFile.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(BinaryManifestDocument.serializer(), manifestFile.readText())
        }.getOrNull()?.entries ?: emptyList()
    }

    fun write(workspaceRoot: File, entries: List<BinaryManifestEntry>) {
        val manifestFile = manifestFile(workspaceRoot)
        manifestFile.parentFile?.mkdirs()
        val text = json.encodeToString(
            BinaryManifestDocument.serializer(),
            BinaryManifestDocument(entries)
        )
        val temp = File.createTempFile("manifest", ".part", manifestFile.parentFile)
        temp.writeText(text)
        if (!temp.renameTo(manifestFile)) {
            manifestFile.writeText(text)
            temp.delete()
        }
    }

    fun forget(workspaceRoot: File) {
        manifestFile(workspaceRoot).delete()
    }

    private fun manifestFile(workspaceRoot: File): File {
        val relativePath = WorkspacePaths.relativePathOf(workspaceRoot)
        return if (WorkspacePaths.isAdded(relativePath)) {
            File(WorkspacePaths.snapshotDirectory(filesDir, relativePath), DEFAULT_FILE_NAME)
        } else {
            File(filesDir, DEFAULT_FILE_NAME)
        }
    }

    private companion object {
        const val DEFAULT_FILE_NAME = "binaries-manifest.json"
        val json = Json { ignoreUnknownKeys = true }
    }
}
