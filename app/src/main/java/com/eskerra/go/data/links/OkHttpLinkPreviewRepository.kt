package com.eskerra.go.data.links

import com.eskerra.go.core.links.LinkMetadataParser
import com.eskerra.go.core.model.LinkPreview
import com.eskerra.go.core.repository.LinkPreviewRepository
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Fetches preview metadata and keeps it on disk: a week for a page that answered, an hour for one
 * that failed, so an unreachable link is not retried on every visit.
 */
class OkHttpLinkPreviewRepository(
    client: OkHttpClient,
    private val cacheDirectory: () -> File,
    private val now: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : LinkPreviewRepository {

    private val client = client.newBuilder()
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val memory = ConcurrentHashMap<String, LinkPreview>()

    override fun cached(url: String): LinkPreview? = memory[url]

    override suspend fun load(url: String): LinkPreview? = withContext(ioDispatcher) {
        val file = File(cacheDirectory(), digest(url))
        val stored = read(file)
        val preview = if (stored != null) {
            stored.preview
        } else {
            fetch(url).also { write(file, it) }
        }
        preview?.also { memory[url] = it }
    }

    private class Stored(val preview: LinkPreview?)

    private suspend fun fetch(url: String): LinkPreview? = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
            .header("Accept-Language", "en;q=0.8,*;q=0.5")
            .build()
        client.newCall(request).await().use(::parse)
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun parse(response: Response): LinkPreview? {
        val body = response.body ?: return null
        if (!response.isSuccessful) return null
        val source = body.source()
        source.request(BODY_CAP_BYTES)
        val bytes = source.buffer.readByteArray(minOf(source.buffer.size, BODY_CAP_BYTES))
        val charset = body.contentType()?.charset() ?: Charsets.UTF_8
        return LinkMetadataParser.parse(String(bytes, charset), response.request.url.toString())
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) =
                continuation.resume(response) { response.close() }
        })
    }

    private fun read(file: File): Stored? = runCatching {
        if (!file.isFile) return null
        val json = Json.parseToJsonElement(file.readText()).jsonObject
        val failed = json["failed"]?.jsonPrimitive?.content == "true"
        val age = now() - json.getValue("at").jsonPrimitive.content.toLong()
        if (age > if (failed) FAILURE_TTL_MS else SUCCESS_TTL_MS) return null
        fun text(key: String) = json[key]?.jsonPrimitive?.contentOrNull
        Stored(
            if (failed) {
                null
            } else {
                LinkPreview(
                    title = text("title"),
                    siteName = text("siteName"),
                    description = text("description"),
                    imageUrls = json["images"]?.jsonArray.orEmpty()
                        .map { it.jsonPrimitive.content }
                )
            }
        )
    }.getOrNull()

    private fun write(file: File, preview: LinkPreview?) {
        fun text(value: String?) = value?.let(::JsonPrimitive) ?: JsonNull
        val json = JsonObject(
            mapOf(
                "at" to JsonPrimitive(now()),
                "failed" to JsonPrimitive(preview == null),
                "title" to text(preview?.title),
                "siteName" to text(preview?.siteName),
                "description" to text(preview?.description),
                "images" to JsonArray(preview?.imageUrls.orEmpty().map(::JsonPrimitive))
            )
        )
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.toString())
        }
    }

    private fun digest(url: String): String = MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android) LinkPreview/1.0"
        const val TIMEOUT_SECONDS = 8L
        const val BODY_CAP_BYTES = 1_500_000L
        const val FAILURE_TTL_MS = 60L * 60 * 1000
        const val SUCCESS_TTL_MS = 7L * 24 * FAILURE_TTL_MS
    }
}
