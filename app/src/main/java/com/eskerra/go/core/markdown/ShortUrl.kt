package com.eskerra.go.core.markdown

import java.net.URI

/** The label a bare URL is shown with. The host is never cut, so a link keeps saying where it goes. */
object ShortUrl {

    private const val MAX_LENGTH = 32

    /** [url] itself when its host cannot be read or it carries user info. */
    fun of(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return url
        if (uri.host == null || uri.rawUserInfo != null) return url

        val full = url.substringAfter("://").removePrefix("www.").trimEnd('/')
        if (full.length <= MAX_LENGTH) return full

        val host = uri.rawAuthority.removePrefix("www.")
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val hasMore = segments.size > 1 || uri.rawQuery != null || uri.rawFragment != null
        val first = segments.firstOrNull()
        val withFirst = "$host/$first/…"
        return when {
            first != null && hasMore && withFirst.length <= MAX_LENGTH -> withFirst
            segments.isEmpty() && !hasMore -> host
            else -> "$host/…"
        }
    }
}
