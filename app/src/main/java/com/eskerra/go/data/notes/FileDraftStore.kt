package com.eskerra.go.data.notes

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.Draft
import com.eskerra.go.core.repository.DraftStore
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One file per draft, per workspace, in app-private storage. Best effort: failures lose no note. */
class FileDraftStore(filesDir: File, config: WorkspaceConfig) : DraftStore {

    private val directory = File(
        filesDir,
        "drafts/" +
            hash("${config.relativePath}|${config.remoteUri}|${config.setupCompletedAtEpochMs}")
    )

    override suspend fun read(key: String): Draft? = withContext(Dispatchers.IO) {
        runCatching {
            val stored = file(key).readText()
            val header = stored.substringBefore('\n')
            val body = stored.substring(header.length + 1)
            val baseLength = header.toInt()
            Draft(body.substring(0, baseLength), body.substring(baseLength))
        }.getOrNull()
    }

    override suspend fun write(key: String, draft: Draft) {
        withContext(Dispatchers.IO) {
            runCatching {
                directory.mkdirs()
                val temporary = File.createTempFile("draft", ".tmp", directory)
                temporary.writeText("${draft.base.length}\n${draft.base}${draft.text}")
                check(temporary.renameTo(file(key)))
            }
        }
    }

    override suspend fun clear(key: String) {
        withContext(Dispatchers.IO) { file(key).delete() }
    }

    suspend fun forgetAll() {
        withContext(Dispatchers.IO) { directory.deleteRecursively() }
    }

    private fun file(key: String) = File(directory, hash(key))

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
