package com.eskerra.go.app

/**
 * Where a share must send the app so the compose pill is on screen. It writes a note on a
 * Noteflow's Home, its inbox and in a note. On search the pill drives the query, and on More it only
 * leads there, so neither is a target.
 */
internal enum class ShareNavAction {
    /** The pill is already visible and pointed at the draft; keep the user where they are. */
    NoOp,

    /** On More or in search: go to Home, where the draft is visible. */
    ShowHome,

    /** A Board has no composer: go to the last Noteflow's Home, where the draft is visible. */
    ShowNoteflowHome
}

internal fun shareNavAction(currentRoute: String?, noteflowActive: Boolean): ShareNavAction = when {
    !noteflowActive -> ShareNavAction.ShowNoteflowHome
    currentRoute == AppRoute.MORE || AppRoute.isSearchRoute(currentRoute) ->
        ShareNavAction.ShowHome
    else -> ShareNavAction.NoOp
}
