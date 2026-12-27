package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.TodayHubNavigation
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.core.todayhub.WeekRowTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate

/** A one-time request to bring an opened week into view. */
data class WeekReveal(val requestId: Long, val target: WeekRowTarget, val anchor: WeekLineAnchor?)

/**
 * The week the user picked, and the pending [reveal] of it. A pick survives reloads, and ends with
 * a week reset, another noteflow or a new day.
 */
internal class WeekSelection(private val today: () -> LocalDate) {
    private var picked: WeekRowTarget? = null
    private var pickedOn: LocalDate? = null
    private var requests = 0L

    private val pending = MutableStateFlow<WeekReveal?>(null)
    val reveal: StateFlow<WeekReveal?> = pending.asStateFlow()

    fun pick(target: WeekRowTarget) {
        picked = target
        pickedOn = today()
        pending.value = null
    }

    fun open(target: WeekRowTarget, anchor: WeekLineAnchor?) {
        pick(target)
        pending.value = WeekReveal(++requests, target, anchor)
    }

    fun clear() {
        picked = null
        pending.value = null
    }

    fun onRevealed(requestId: Long) {
        if (pending.value?.requestId == requestId) pending.value = null
    }

    /** The picked week of [hubId], or null to show the current one. */
    fun stemFor(hubId: NoteId): String? =
        picked?.takeIf { it.hubId == hubId && pickedOn == today() }?.weekStartStem

    /** [stems] including the picked week of [hubId], which may have no file. */
    fun navigable(hubId: NoteId, stems: List<String>): List<String> =
        stemFor(hubId)?.let { TodayHubNavigation.navigableWeekStems(stems, it) } ?: stems
}
