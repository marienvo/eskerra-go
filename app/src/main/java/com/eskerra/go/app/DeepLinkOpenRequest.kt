package com.eskerra.go.app

/**
 * One inbound note deep-link intent. [handled] stays with it so Activity recreation cannot replay
 * an already-processed link, and Recents launches never re-open an older link.
 */
data class DeepLinkOpenRequest(
    val rawUri: String? = null,
    val requestId: Long = 0L,
    val handled: Boolean = false
) {
    val isPending: Boolean get() = !handled && !rawUri.isNullOrBlank()

    /** An unrelated intent (launcher, share, notification) must not displace a pending deep link. */
    fun receive(uri: String?): DeepLinkOpenRequest = if (uri.isNullOrBlank()) {
        this
    } else {
        DeepLinkOpenRequest(
            rawUri = uri,
            requestId = requestId + 1L,
            handled = false
        )
    }

    fun markHandled(id: Long): DeepLinkOpenRequest =
        if (requestId == id) copy(handled = true) else this

    companion object {
        fun initial(
            recreated: Boolean,
            saved: DeepLinkOpenRequest?,
            intentUri: String?,
            fromHistory: Boolean
        ): DeepLinkOpenRequest {
            val empty = DeepLinkOpenRequest()
            return when {
                recreated -> saved ?: empty
                fromHistory -> empty
                else -> empty.receive(intentUri)
            }
        }
    }
}
