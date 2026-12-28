package com.eskerra.go.feature.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.ShellEdgeScrimReveal
import com.eskerra.go.app.shellScrollContentPadding

/** One way out of the More page. [tint] colors the icon when it has something to tell. */
data class MoreTile(
    val route: String,
    val title: String,
    val icon: ImageVector,
    val tint: Color? = null
)

private const val COLUMNS = 2
private val TileGap = 12.dp
private val TileMinHeight = 112.dp

/** Stateless page of tiles. The search bar below it belongs to the shell. */
@Composable
fun MoreScreen(
    tiles: List<MoreTile>,
    onOpen: (route: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    ShellEdgeScrimReveal(scrollState)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(shellScrollContentPadding()),
        verticalArrangement = Arrangement.spacedBy(TileGap)
    ) {
        Text(
            text = "More",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() }
        )
        tiles.chunked(COLUMNS).forEach { row ->
            // Tiles side by side are equally high, whatever their text needs.
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(TileGap)
            ) {
                row.forEach { tile -> Tile(tile) { onOpen(tile.route) } }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RowScope.Tile(tile: MoreTile, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .heightIn(min = TileMinHeight)
            .semantics { role = Role.Button },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = tile.icon,
                contentDescription = null,
                tint = tile.tint ?: MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = tile.title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}
