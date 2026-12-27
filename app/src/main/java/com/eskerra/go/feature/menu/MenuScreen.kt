package com.eskerra.go.feature.menu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** A hamburger menu entry: a stable [id] for click routing and a (possibly dynamic) [label]. */
data class MenuEntry(val id: String, val label: String)

/**
 * Stateless menu content for the hamburger overlay. Receives entries and reports the tapped entry's
 * id through [onItemClick]. It sits inside the menu drawer.
 */
@Composable
fun MenuScreen(
    items: List<MenuEntry>,
    onItemClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    status: MenuEntry? = null
) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Text(
                text = "Menu",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(16.dp)
            )
        }
        if (status != null) {
            item {
                MenuRow(status, onItemClick)
                HorizontalDivider()
            }
        }
        items(items) { entry -> MenuRow(entry, onItemClick) }
    }
}

@Composable
private fun MenuRow(entry: MenuEntry, onClick: (String) -> Unit) {
    ListItem(
        headlineContent = { Text(entry.label) },
        // Let the drawer's container color show through instead of painting `surface` on it.
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(entry.id) }
    )
}
