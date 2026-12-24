package com.eskerra.go.app

import com.eskerra.go.core.model.NoteId

/** One notification tap. [handled] stays with it so recreation cannot replay a finished tap. */
data class NotificationOpenRequest(
    val noteIds: List<String>,
    val requestId: Long = 0,
    val handled: Boolean = false
) {
    internal fun destination(launchSettled: Boolean): String? {
        if (!launchSettled || handled) return null
        return when (noteIds.size) {
            0 -> null
            1 -> AppRoute.notificationNote(NoteId(noteIds.single()))
            else -> AppRoute.NOTIFICATION_LIST
        }
    }

    /** An intent without notes (launcher, share) must not displace a pending tap. */
    internal fun receive(noteIds: List<String>): NotificationOpenRequest =
        if (noteIds.isEmpty()) this else NotificationOpenRequest(noteIds, requestId + 1)

    companion object {
        /**
         * What the Activity starts with. After recreation the saved state is the truth: the
         * launch intent is the original one and may already have been handled. The same goes
         * for a relaunch from Recents.
         */
        internal fun initial(
            recreated: Boolean,
            saved: NotificationOpenRequest?,
            intentNoteIds: List<String>,
            fromHistory: Boolean
        ): NotificationOpenRequest {
            val empty = NotificationOpenRequest(emptyList())
            return when {
                recreated -> saved ?: empty
                fromHistory -> empty
                else -> empty.receive(intentNoteIds)
            }
        }
    }
}
