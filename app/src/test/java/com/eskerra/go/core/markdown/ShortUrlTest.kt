package com.eskerra.go.core.markdown

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortUrlTest {

    @Test
    fun shortUrlLosesOnlyItsSchemeAndWww() {
        assertEquals("example.com/a?b=1", ShortUrl.of("https://www.example.com/a?b=1"))
        assertEquals("example.com", ShortUrl.of("http://example.com/"))
    }

    @Test
    fun longUrlKeepsTheHostAndFirstPartOfThePath() {
        assertEquals(
            "github.com/someone/…",
            ShortUrl.of("https://github.com/someone/a-rather-long-repository/pull/165")
        )
    }

    @Test
    fun longFirstPartIsLeftOutToo() {
        assertEquals(
            "example.com/…",
            ShortUrl.of("https://example.com/an-article-with-a-very-long-slug-indeed")
        )
    }

    @Test
    fun theHostIsNeverCut() {
        val host = "a-very-long-host-name-that-goes-on.example.com"

        assertEquals("$host/…", ShortUrl.of("https://$host/path"))
        assertEquals(host, ShortUrl.of("https://$host"))
    }

    @Test
    fun urlsThatCouldMisleadStayWhole() {
        val userInfo = "https://github.com@evil.example.com/a-very-long-path-segment"
        val unreadable = "https://exa_mple.com/a-very-long-path-segment-here"

        assertEquals(userInfo, ShortUrl.of(userInfo))
        assertEquals(unreadable, ShortUrl.of(unreadable))
    }
}
