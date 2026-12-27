package com.eskerra.go.app

import java.net.URLEncoder

/**
 * Encodes a value, slashes included, into a single safe route segment. There is no counterpart:
 * Navigation decodes arguments itself.
 */
object NoteRouteCodec {

    private const val UTF_8 = "UTF-8"

    fun encode(noteIdValue: String): String =
        URLEncoder.encode(noteIdValue, UTF_8).replace("+", "%20")
}
