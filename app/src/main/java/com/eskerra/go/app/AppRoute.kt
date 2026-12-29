package com.eskerra.go.app

import com.eskerra.go.core.model.NoteId

enum class NoteOpenSource(val routeValue: String) {
    IN_APP("in-app"),
    NOTIFICATION("notification")
}

/**
 * Single, centralized place that defines every navigation route in the app.
 * Values are encoded here at the route boundary. Navigation decodes them before it hands them out
 * as arguments, so an argument is used as it is: decoding it again breaks names with `%` or `+`.
 */
object AppRoute {
    const val HOME_GRAPH = "home-graph"

    const val HOME = "home"
    const val INBOX = "inbox"
    const val RECENT = "recent"
    const val MORE = "more"
    const val SEARCH = "search"
    const val SYNC = "sync"
    const val SYNC_SETTINGS = "sync-settings"
    const val REMINDER_SETTINGS = "reminder-settings"
    const val REPOSITORIES = "repositories"
    const val ADD_REPOSITORY = "add-repository"
    const val NOTIFICATION_LIST = "notification-list"

    const val NOTE_ARG = "noteId"
    const val NOTE_SOURCE_ARG = "source"
    const val NOTE_PATTERN = "note/{$NOTE_ARG}?$NOTE_SOURCE_ARG={$NOTE_SOURCE_ARG}"

    const val EDITOR_ARG = "noteId"
    const val EDITOR_PATTERN = "editor/{$EDITOR_ARG}"

    /** Builds a concrete note route, encoding the id for safe use in a URL path. */
    fun note(id: NoteId, source: NoteOpenSource = NoteOpenSource.IN_APP): String {
        val route = "note/${NoteRouteCodec.encode(id.value)}"
        return if (source == NoteOpenSource.IN_APP) {
            route
        } else {
            "$route?$NOTE_SOURCE_ARG=${source.routeValue}"
        }
    }

    fun notificationNote(id: NoteId): String = note(id, NoteOpenSource.NOTIFICATION)

    /** Builds a concrete editor route, encoding the id for safe use in a URL path. */
    fun editor(id: NoteId): String = "editor/${NoteRouteCodec.encode(id.value)}"

    /** The note a route argument names; Navigation has already decoded it. */
    fun noteIdOf(argument: String): NoteId = NoteId(argument)

    fun isNotificationNoteSource(raw: String?): Boolean =
        raw == NoteOpenSource.NOTIFICATION.routeValue

    /** Whether [route] is the vault search destination. */
    internal fun isSearchRoute(route: String?): Boolean = route == SEARCH

    /** Whether [route] is a concrete note-reader destination (not the nav graph pattern). */
    internal fun isConcreteNoteRoute(route: String?): Boolean {
        if (route == null || route == NOTE_PATTERN) return false
        val prefix = NOTE_PATTERN.substringBefore("{")
        return route.startsWith(prefix)
    }

    /**
     * Whether [route] is the note reader, in either form seen from `NavBackStackEntry`:
     * `NavDestination.route` reports the raw pattern [NOTE_PATTERN] (arguments are read
     * separately), while a route built by [note] and compared elsewhere is concrete.
     */
    internal fun isNoteReaderRoute(route: String?): Boolean =
        route == NOTE_PATTERN || isConcreteNoteRoute(route)

    /** Whether the shell shows its Back button on [route]. */
    internal fun hasBackButton(route: String?): Boolean =
        isNoteReaderRoute(route) || isBelowMore(route)

    /** The screens the tiles of [MORE] lead to. */
    internal fun isBelowMore(route: String?): Boolean = route == SYNC ||
        route == SYNC_SETTINGS ||
        route == REMINDER_SETTINGS ||
        route == REPOSITORIES ||
        route == ADD_REPOSITORY
}
