package com.eskerra.go.app

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.eskerra.go.data.notifications.NotificationDelivery

/** The Activity's current notification tap, carried through recreation and process death. */
class NotificationOpenState internal constructor(initial: NotificationOpenRequest) {
    var request by mutableStateOf(initial)
        private set

    fun receive(intent: Intent) {
        request = request.receive(intent.noteIds())
    }

    internal fun markHandled(requestId: Long) {
        if (request.requestId == requestId) request = request.copy(handled = true)
    }

    fun save(outState: Bundle) {
        outState.putStringArrayList(KEY_NOTE_IDS, ArrayList(request.noteIds))
        outState.putLong(KEY_REQUEST_ID, request.requestId)
        outState.putBoolean(KEY_HANDLED, request.handled)
    }

    companion object {
        private const val KEY_NOTE_IDS = "notificationOpen.noteIds"
        private const val KEY_REQUEST_ID = "notificationOpen.requestId"
        private const val KEY_HANDLED = "notificationOpen.handled"

        fun create(savedInstanceState: Bundle?, intent: Intent) = NotificationOpenState(
            NotificationOpenRequest.initial(
                recreated = savedInstanceState != null,
                saved = savedInstanceState?.getStringArrayList(KEY_NOTE_IDS)?.let {
                    NotificationOpenRequest(
                        noteIds = it,
                        requestId = savedInstanceState.getLong(KEY_REQUEST_ID),
                        handled = savedInstanceState.getBoolean(KEY_HANDLED)
                    )
                },
                intentNoteIds = intent.noteIds(),
                fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
            )
        )

        private fun Intent.noteIds(): List<String> =
            getStringArrayListExtra(NotificationDelivery.EXTRA_NOTE_IDS).orEmpty()
    }
}
