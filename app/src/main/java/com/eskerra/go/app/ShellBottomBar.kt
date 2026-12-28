package com.eskerra.go.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val DISABLED_ALPHA = 0.38f
private const val INACTIVE_TAB_ALPHA = 0.6f

private val BarPadding = 8.dp
private val ItemMinHeight = 56.dp
private val IconBoxHeight = 32.dp

/** The height of a [ShellBottomBar] above the navigation bar. It grows with large text. */
@Composable
internal fun shellBottomBarHeight(): Dp {
    val label = with(LocalDensity.current) {
        MaterialTheme.typography.labelMedium.lineHeight.toDp()
    }
    return shellBottomBarHeight(label)
}

internal fun shellBottomBarHeight(labelHeight: Dp): Dp =
    maxOf(ItemMinHeight, IconBoxHeight + labelHeight) + BarPadding * 2

/**
 * The bar at the bottom of the screen: the tabs, or in their place the actions for an inbox
 * selection. It has the color of the page. Both are this one bar, so that one turns into the other without anything moving.
 * [above] grows the bar upwards.
 */
@Composable
internal fun ShellBottomBar(
    modifier: Modifier = Modifier,
    above: @Composable ColumnScope.() -> Unit = {},
    items: @Composable RowScope.() -> Unit
) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.navigationBarsPadding()) {
            above()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(shellBottomBarHeight())
                    .padding(vertical = BarPadding),
                content = items
            )
        }
    }
}

/**
 * An icon with its name under it; all of them are equally wide. [selected] is null for an action
 * and says for a tab whether it is the active one: that one is bright and bold, the others are dimmed.
 */
@Composable
internal fun RowScope.ShellBarItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean? = null,
    badge: @Composable BoxScope.() -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val touch = if (selected == null) {
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier.selectable(selected, enabled = enabled, role = Role.Tab, onClick = onClick)
    }
    val color = if (selected == false) {
        colors.onSurface.copy(alpha = INACTIVE_TAB_ALPHA)
    } else {
        colors.onSurface
    }
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .then(touch)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.height(IconBoxHeight), contentAlignment = Alignment.Center) {
            BadgedBox(badge = badge) {
                Icon(imageVector = icon, contentDescription = null, tint = color)
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = if (selected == true) FontWeight.Bold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
