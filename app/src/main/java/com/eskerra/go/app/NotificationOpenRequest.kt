package com.eskerra.go.app

import com.eskerra.go.core.model.NoteId

/** One notification tap. [handled] stays with it so recreation cannot replay a finished tap. */
data class NotificationOpenRequest(
    val noteIds: List<String>,
    val requestId: Long = 0,
    val handled: Boolean = false,
    /** Line anchor per note in [noteIds], or empty where there is none. */
    val anchors: List<String> = emptyList(),
    /** Path of the repository [noteIds] are in; null for a notification of an older version. */
    val repository: String? = null
) {
    /** The same path can be another note, or none, in another repository. */
    internal fun isAbout(relativePath: String): Boolean =
        repository == null || repository == relativePath

    internal fun anchorFor(noteId: String): String? =
        anchors.getOrNull(noteIds.indexOf(noteId))?.takeIf { it.isNotEmpty() }

    internal fun destination(launchSettled: Boolean): String? {
        if (!launchSettled || handled) return null
        return when (noteIds.size) {
            0 -> null
            1 -> AppRoute.notificationNote(NoteId(noteIds.single()))
            else -> AppRoute.NOTIFICATION_LIST
        }
    }

    /** An intent without notes (launcher, share) must not displace a pending tap. */
    internal fun receive(
        noteIds: List<String>,
        anchors: List<String> = emptyList(),
        repository: String? = null
    ): NotificationOpenRequest = if (noteIds.isEmpty()) {
        this
    } else {
        NotificationOpenRequest(
            noteIds,
            requestId + 1,
            anchors = anchors,
            repository = repository
        )
    }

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
            fromHistory: Boolean,
            intentAnchors: List<String> = emptyList(),
            intentRepository: String? = null
        ): NotificationOpenRequest {
            val empty = NotificationOpenRequest(emptyList())
            return when {
                recreated -> saved ?: empty
                fromHistory -> empty
                else -> empty.receive(intentNoteIds, intentAnchors, intentRepository)
            }
        }
    }
}
