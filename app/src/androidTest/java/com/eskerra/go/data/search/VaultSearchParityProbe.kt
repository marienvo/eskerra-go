package com.eskerra.go.data.search

import android.content.Context
import android.os.Bundle
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.search.VaultSearchNoteResult
import com.eskerra.go.core.usecase.MaintainVaultSearchIndex
import com.eskerra.go.core.usecase.SearchVault
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import kotlin.system.measureNanoTime
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultSearchParityProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    @Test
    fun fts5() = runBlocking {
        withVault { filesDir, vault, queries ->
            val config = WorkspaceConfig(
                name = "Search parity",
                relativePath = WorkspacePaths.DEFAULT_RELATIVE_PATH,
                remoteUri = null,
                branch = "main",
                setupCompletedAtEpochMs = 0L
            )
            val repository = SqliteVaultSearchRepository(context)
            val maintain = MaintainVaultSearchIndex(repository)
            val search = SearchVault(repository)
            var indexed = 0
            val rssBefore = memoryKiB("VmRSS")
            val buildNs = measureNanoTime {
                for (attempt in 1..20) {
                    maintain(config, filesDir).getOrThrow()
                    val status = repository.status(config, filesDir)
                    if (status.bodiesIndexReady) {
                        indexed = status.indexedNotes
                        break
                    }
                }
                check(indexed > 0) { "FTS5 body index did not finish" }
            }
            val peak = memoryKiB("VmHWM")
            val database = VaultSearchPathHasher.indexDatabaseFile(filesDir, vault.canonicalFile)
            val indexBytes = database.length()
            emit("fts5", buildNs, indexed, indexBytes, rssBefore, peak, queries) { query ->
                search(config, filesDir, query, searchId = 1).getOrThrow().notes.toJson()
            }
        }
    }

    @Test
    fun tantivy() = runBlocking {
        // Ordinary instrumentation builds omit the experiment's native library.
        assumeTrue(runCatching { System.loadLibrary("search_parity") }.isSuccess)
        withVault { filesDir, vault, queries ->
            val native = SearchParityNative()
            val indexDir = File(filesDir, "tantivy")
            val rssBefore = memoryKiB("VmRSS")
            val buildNs: Long
            val indexed: Int
            try {
                buildNs = measureNanoTime {
                    val result = JSONObject(
                        native.initialize(
                            vault.absolutePath.toNativeBytes(),
                            indexDir.absolutePath.toNativeBytes()
                        ).decodeToString()
                    )
                    check(!result.has("error")) { result.toString() }
                    indexed = result.getInt("indexed")
                }
                val peak = memoryKiB("VmHWM")
                val indexBytes = indexDir.walkTopDown().filter(File::isFile).sumOf(File::length)
                emit("tantivy", buildNs, indexed, indexBytes, rssBefore, peak, queries) { query ->
                    JSONArray(native.query(query.toNativeBytes()).decodeToString())
                }
            } finally {
                native.close()
            }
        }
    }

    private suspend fun withVault(block: suspend (File, File, JSONObject) -> Unit) {
        val fixture = instrumentation.context.assets.open("search-parity.json").bufferedReader()
            .use { JSONObject(it.readText()) }
        val filesDir = context.cacheDir.resolve("search-parity-${System.nanoTime()}")
        val vault = filesDir.resolve(WorkspacePaths.DEFAULT_RELATIVE_PATH).apply { mkdirs() }
        try {
            val notes = fixture.getJSONObject("notes")
            for (path in notes.keys()) {
                vault.fixtureFile(path).writeText(notes.getString(path))
            }
            vault.fixtureFile(fixture.getString("oversizePath"))
                .writeBytes(ByteArray(fixture.getInt("oversizeBytes")) { 'x'.code.toByte() })
            vault.fixtureFile(fixture.getString("invalidUtf8Path"))
                .writeBytes(byteArrayOf(0xff.toByte(), 0xfe.toByte()))
            val bulk = fixture.getJSONObject("bulk")
            val repeatedLine = bulk.getString("line").repeat(bulk.getInt("repetitions"))
            val body = bulk.getString("firstLine") + repeatedLine
            for (number in 0 until bulk.getInt("count")) {
                val suffix = number.toString().padStart(3, '0')
                vault.fixtureFile("Bulk/Note $suffix.md").writeText(body)
            }
            block(filesDir, vault, fixture.getJSONObject("queries"))
        } finally {
            check(filesDir.deleteRecursively()) { "Cannot clean search parity fixture" }
        }
    }

    private fun File.fixtureFile(path: String): File = resolve(path).apply { parentFile?.mkdirs() }

    private suspend fun emit(
        engine: String,
        buildNs: Long,
        indexed: Int,
        indexBytes: Long,
        rssBeforeKiB: Long,
        peakKiB: Long,
        queries: JSONObject,
        search: suspend (String) -> JSONArray
    ) {
        for (id in queries.keys()) {
            search(queries.getString(id))
        }
        val results = JSONObject()
        val timings = JSONObject()
        for (id in queries.keys()) {
            val query = queries.getString(id)
            val samples = JSONArray()
            var notes = JSONArray()
            repeat(7) {
                samples.put(measureNanoTime { notes = search(query) })
            }
            timings.put(id, samples)
            results.put(id, notes)
        }
        val report = JSONObject()
            .put("engine", engine)
            .put("indexed", indexed)
            .put("buildNs", buildNs)
            .put("indexBytes", indexBytes)
            .put("rssBeforeKiB", rssBeforeKiB)
            .put("peakKiB", peakKiB)
            .put("queryNs", timings)
            .put("results", results)
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { it.write(report.toString().encodeToByteArray()) }
        val chunks = Base64.encodeToString(compressed.toByteArray(), Base64.NO_WRAP).chunked(2000)
        chunks.forEachIndexed { index, chunk ->
            instrumentation.sendStatus(
                0,
                Bundle().apply { putString("searchParity", "$index/${chunks.size}:$chunk") }
            )
        }
    }

    private fun memoryKiB(field: String): Long = File("/proc/self/status").useLines { lines ->
        val statusLine = lines.first { it.startsWith("$field:") }
        statusLine.substringAfter(':').trim().substringBefore(' ').toLong()
    }

    private fun List<VaultSearchNoteResult>.toJson(): JSONArray = JSONArray().also { array ->
        for (note in this) {
            val snippets = JSONArray()
            for (snippet in note.snippets) {
                snippets.put(
                    JSONObject()
                        .put("lineNumber", snippet.lineNumber ?: JSONObject.NULL)
                        .put("text", snippet.text)
                )
            }
            array.put(
                JSONObject()
                    .put("relativePath", note.relativePath)
                    .put("title", note.title)
                    .put("bestField", note.bestField.name.lowercase())
                    .put("matchCount", note.matchCount)
                    .put("score", note.score)
                    .put("snippets", snippets)
            )
        }
    }

    private fun String.toNativeBytes(): ByteArray = encodeToByteArray() + 0.toByte()
}

private class SearchParityNative {
    external fun initialize(vault: ByteArray, indexDir: ByteArray): ByteArray
    external fun query(query: ByteArray): ByteArray
    external fun close()
}
