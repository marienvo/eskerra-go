package com.eskerra.go.app

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The Activity's current note deep link, carried through recreation and warm singleTask intents. */
class DeepLinkOpenState internal constructor(initial: DeepLinkOpenRequest) {
    var request by mutableStateOf(initial)
        private set

    fun receive(intent: Intent?) {
        request = request.receive(intent.deepLinkUri())
    }

    internal fun markHandled(requestId: Long) {
        request = request.markHandled(requestId)
    }

    fun save(outState: Bundle) {
        outState.putString(KEY_RAW_URI, request.rawUri)
        outState.putLong(KEY_REQUEST_ID, request.requestId)
        outState.putBoolean(KEY_HANDLED, request.handled)
    }

    companion object {
        private const val KEY_RAW_URI = "deepLinkOpen.rawUri"
        private const val KEY_REQUEST_ID = "deepLinkOpen.requestId"
        private const val KEY_HANDLED = "deepLinkOpen.handled"

        fun create(savedInstanceState: Bundle?, intent: Intent?): DeepLinkOpenState =
            DeepLinkOpenState(
                DeepLinkOpenRequest.initial(
                    recreated = savedInstanceState != null,
                    saved = savedInstanceState?.let {
                        DeepLinkOpenRequest(
                            rawUri = it.getString(KEY_RAW_URI),
                            requestId = it.getLong(KEY_REQUEST_ID),
                            handled = it.getBoolean(KEY_HANDLED)
                        )
                    },
                    intentUri = intent.deepLinkUri(),
                    fromHistory = (intent?.flags ?: 0) and
                        Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
                )
            )

        private fun Intent?.deepLinkUri(): String? {
            if (this == null || action != Intent.ACTION_VIEW) return null
            val uri = data ?: return null
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            return uri.toString()
        }
    }
}
