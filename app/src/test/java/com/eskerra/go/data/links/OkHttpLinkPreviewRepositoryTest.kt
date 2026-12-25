package com.eskerra.go.data.links

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OkHttpLinkPreviewRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private var requests = 0
    private var status = 200
    private var time = 0L

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        requests++
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(status)
            .message("")
            .body("<head><title>Hi</title></head>".toResponseBody("text/html".toMediaType()))
            .build()
    }.build()

    private fun repository() = OkHttpLinkPreviewRepository(client, { folder.root }, now = { time })

    private fun load() = runBlocking { repository().load("https://a.nl/") }

    @Test
    fun answeredPage_isKeptForAWeek() {
        assertEquals("Hi", load()?.title)
        time += 6 * DAY
        assertEquals("Hi", load()?.title)
        assertEquals(1, requests)

        time += 2 * DAY
        load()
        assertEquals(2, requests)
    }

    @Test
    fun failedPage_isRetriedAfterAnHour() {
        status = 500
        assertNull(load())
        assertNull(load())
        assertEquals(1, requests)

        time += DAY
        status = 200
        assertEquals("Hi", load()?.title)
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
