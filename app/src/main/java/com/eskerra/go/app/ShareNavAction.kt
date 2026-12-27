package com.eskerra.go.app

/**
 * Where a share must send the app so the compose pill is on screen. The pill shows on a Noteflow's
 * Home, a search route, or a note reader — and search is explicitly not a target,
 * because there the pill drives the query rather than the draft.
 */
internal enum class ShareNavAction {
    /** The pill is already visible and pointed at the draft; keep the user where they are. */
    NoOp,

    /** In search: leave the search route so the pill returns to note mode. */
    PopSearch,

    /** A Board has no pill: go to the last Noteflow's Home, where the draft is visible. */
    ShowNoteflowHome
}

internal fun shareNavAction(currentRoute: String?, noteflowActive: Boolean): ShareNavAction = when {
    !noteflowActive -> ShareNavAction.ShowNoteflowHome
    AppRoute.isSearchRoute(currentRoute) -> ShareNavAction.PopSearch
    else -> ShareNavAction.NoOp
}
