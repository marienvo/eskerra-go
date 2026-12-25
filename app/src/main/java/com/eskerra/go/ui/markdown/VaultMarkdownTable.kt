package com.eskerra.go.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

private val MIN_COLUMN_WIDTH = 140.dp

/** A pipe table whose cells wrap; it scrolls sideways once the columns no longer fit. */
@Composable
internal fun VaultMarkdownTable(model: MarkdownComponentModel, decorator: TokenDecorator) {
    val rows = model.node.children.filter {
        it.type == GFMElementTypes.HEADER || it.type == GFMElementTypes.ROW
    }
    val columns = rows.firstOrNull()?.children?.count { it.type == GFMTokenTypes.CELL } ?: 0
    if (columns == 0) return
    BoxWithConstraints(
        modifier = Modifier.background(
            VaultMarkdownTokens.CodeBackground,
            RoundedCornerShape(8.dp)
        )
    ) {
        val columnWidth = max(MIN_COLUMN_WIDTH, maxWidth / columns)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            rows.forEach { row ->
                val header = row.type == GFMElementTypes.HEADER
                val style = if (header) {
                    model.typography.table.copy(fontWeight = FontWeight.Bold)
                } else {
                    model.typography.table
                }
                Row {
                    row.children.filter { it.type == GFMTokenTypes.CELL }.forEach { cell ->
                        EskerraText(
                            model.content,
                            cell,
                            style,
                            decorator,
                            modifier = Modifier.width(columnWidth).padding(8.dp)
                        )
                    }
                }
                if (header) {
                    HorizontalDivider(
                        modifier = Modifier.width(columnWidth * columns),
                        color = VaultMarkdownTokens.CodeBorder
                    )
                }
            }
        }
    }
}
