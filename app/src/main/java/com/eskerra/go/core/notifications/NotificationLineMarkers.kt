package com.eskerra.go.core.notifications

private val quoteOrHeading = Regex("""^(?:(?:>|#+) )+""")
private val listMarker = Regex("""^(?:[-*+]|[0-9]+[.)])\s+""")

internal fun stripNotificationLineMarkers(line: String): String {
    val trimmed = line.trimStart { it.isWhitespace() || it == '\uFEFF' }
    val withoutPrefix = quoteOrHeading.replaceFirst(trimmed, "")
    return listMarker.replaceFirst(withoutPrefix, "").trim()
}
