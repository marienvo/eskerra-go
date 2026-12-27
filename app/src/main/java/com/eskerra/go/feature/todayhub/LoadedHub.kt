package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.todayhub.TodayHubData
import com.eskerra.go.core.todayhub.TodayHubLabels
import com.eskerra.go.core.todayhub.TodayHubNavigation
import com.eskerra.go.core.todayhub.TodayHubSnapshot
import com.eskerra.go.core.todayhub.TodayHubWeeks
import kotlinx.datetime.LocalDate

/** Each normal day occupies one progress segment of weight; the merged weekend doubles it. */
private const val PROGRESS_CELL_WEIGHT = 1

/** Resolved hub context plus the navigation window derived from it. */
internal data class LoadedHub(
    val data: TodayHubData,
    val navigableStems: List<String>,
    val selectedStem: String
) {
    fun toContent(
        today: LocalDate,
        rowLoading: Boolean,
        prepared: PreparedRow?
    ): TodayHubUiState.Content? {
        val weekStart = TodayHubWeeks.parseRowStem(selectedStem) ?: return null
        val currentWeekStart = TodayHubWeeks.weekStartForDate(today, data.settings.start)
        return TodayHubUiState.Content(
            hubs = data.hubs,
            activeHubId = data.activeHubId,
            folderLabel = data.folderLabel,
            registry = data.registry,
            columnHeaders = listOf<String?>(null) + data.settings.columns,
            selectedWeekStem = selectedStem,
            weekTitle = TodayHubLabels.weekTitle(weekStart, currentWeekStart),
            isCurrentWeek = weekStart == currentWeekStart,
            weekRangeLabel = TodayHubLabels.weekRangeShort(weekStart, today),
            canGoPrev = TodayHubNavigation.hasPrev(navigableStems, selectedStem),
            canGoNext = TodayHubNavigation.hasNext(navigableStems, selectedStem),
            progressSegments = TodayHubWeeks.weekProgressSegments(
                progress = TodayHubWeeks.weekProgress(weekStart, today),
                weekStart = weekStart,
                now = today,
                cellPx = PROGRESS_CELL_WEIGHT,
                gapPx = 0
            ),
            row = prepared?.row,
            rowLoading = rowLoading,
            datedLinks = data.datedLinks,
            columns = prepared?.columns.orEmpty()
        )
    }

    fun toSnapshot(content: TodayHubUiState.Content) = TodayHubSnapshot(
        hubs = content.hubs,
        activeHubId = content.activeHubId,
        settings = data.settings,
        availableWeekStems = data.availableWeekStems,
        selectedWeekStem = content.selectedWeekStem,
        row = content.row,
        datedLinks = content.datedLinks
    )
}
