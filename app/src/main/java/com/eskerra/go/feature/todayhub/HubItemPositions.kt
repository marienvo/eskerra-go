package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.todayhub.WeekLineLocator

/** Keys and positions of the items that `todayHubItems` adds for a loaded hub. */
internal const val HUB_WEEK_KEY = "hub-week"

internal fun columnTextName(weekStem: String, column: Int): String = "$weekStem-$column"

internal fun hubTextKey(name: String, index: Int): String = "hub-text-$name-$index"

/**
 * How many items the hub has and where one sits among them: a top spacer, the intro, the week
 * bar, per column a header and its blocks, and a bottom spacer.
 */
internal data class HubItemPositions(val count: Int, val index: Int, val key: String) {
    companion object {
        /** The week bar, or the block at [location]. */
        fun of(
            state: TodayHubUiState.Content,
            location: WeekLineLocator.Location?
        ): HubItemPositions {
            val week = 1 + state.intro.blocks.size
            val sizes = List(state.columnHeaders.size) {
                state.columns.getOrNull(it)?.blocks?.size ?: 0
            }
            val count = week + 1 + sizes.sumOf { it + 1 } + 1
            if (location == null) return HubItemPositions(count, week, HUB_WEEK_KEY)
            val columnStart = week + 1 + sizes.take(location.column).sumOf { it + 1 }
            return HubItemPositions(
                count = count,
                index = columnStart + 1 + location.block,
                key = hubTextKey(
                    columnTextName(state.selectedWeekStem, location.column),
                    location.block
                )
            )
        }
    }
}
