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
    val selectedStem: String,
    val intro: HubMarkdown
) {
    fun toContent(
        today: LocalDate,
        rowLoading: Boolean,
        prepared: PreparedRow?
    ): TodayHubUiState.Content? {
        val weekStart = TodayHubWeeks.parseRowStem(selectedStem) ?: return null
        return TodayHubUiState.Content(
            hubs = data.hubs,
            activeHubId = data.activeHubId,
            folderLabel = data.folderLabel,
            introMarkdown = data.introMarkdown,
            registry = data.registry,
            columnHeaders = listOf(TodayHubLabels.weekDateLong(weekStart)) + data.settings.columns,
            selectedWeekStem = selectedStem,
            weekRangeLabel = TodayHubLabels.weekRangeShort(weekStart),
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
            intro = intro,
            columns = prepared?.columns.orEmpty()
        )
    }

    fun toSnapshot(content: TodayHubUiState.Content) = TodayHubSnapshot(
        hubs = content.hubs,
        activeHubId = content.activeHubId,
        settings = data.settings,
        introMarkdown = content.introMarkdown,
        availableWeekStems = data.availableWeekStems,
        selectedWeekStem = content.selectedWeekStem,
        row = content.row,
        datedLinks = content.datedLinks
    )
}
