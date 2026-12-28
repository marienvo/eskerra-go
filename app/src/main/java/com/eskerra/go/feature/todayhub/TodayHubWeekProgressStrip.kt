package com.eskerra.go.feature.todayhub

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.todayhub.TodayHubWeeks.ProgressSegment
import com.eskerra.go.core.todayhub.TodayHubWeeks.SegmentKind

private const val PAST_ALPHA = 0.5f
private const val AHEAD_ALPHA = 0.16f
private val BAR_HEIGHT = 3.dp
private val TODAY_BAR_HEIGHT = 6.dp

/**
 * Week progress strip for the week header (spec §11.5): one bar per day, or six bars with a
 * wide merged weekend, shaded by [SegmentKind]; today's bar is brightest and taller. Segment widths come from `weekProgressSegments`
 * (`widthPx` is used as a layout weight, so a merged weekend is twice as wide).
 */
@Composable
fun TodayHubWeekProgressStrip(segments: List<ProgressSegment>, modifier: Modifier = Modifier) {
    if (segments.isEmpty()) return
    Row(
        modifier = modifier.fillMaxWidth().height(TODAY_BAR_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEach { segment -> ProgressBar(segment) }
    }
}

@Composable
private fun RowScope.ProgressBar(segment: ProgressSegment) {
    val today = MaterialTheme.colorScheme.onSurface
    val color = when (segment.kind) {
        SegmentKind.FILLED -> today.copy(alpha = PAST_ALPHA)
        SegmentKind.CURRENT -> today
        SegmentKind.EMPTY -> today.copy(alpha = AHEAD_ALPHA)
    }
    Box(
        modifier = Modifier
            .weight(segment.widthPx.toFloat().coerceAtLeast(1f))
            .height(if (segment.kind == SegmentKind.CURRENT) TODAY_BAR_HEIGHT else BAR_HEIGHT)
            .clip(RoundedCornerShape(2.dp))
            .background(color)
    )
}
