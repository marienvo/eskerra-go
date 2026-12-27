package com.eskerra.go.ui.markdown

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.markdown.VaultMarkdownPreprocess
import com.eskerra.go.core.model.NoteId
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.compose.components.markdownComponents
import java.io.File
import java.time.LocalDateTime
import org.intellij.markdown.MarkdownTokenTypes

/** Shared markdown component overrides for the vault read-only renderer (spec §8 + §13 images). */
@Composable
fun vaultMarkdownComponents(workspaceRoot: File?, sourceNoteId: NoteId?): MarkdownComponents {
    val settings = LocalMarkdownRenderSettings.current
    val now = remember { LocalDateTime.now() }
    val decorator = remember(settings, now) { TokenDecorator(settings, now) }
    return markdownComponents(
        image = { model ->
            VaultMarkdownImage(
                model = model,
                workspaceRoot = workspaceRoot,
                sourceNoteId = sourceNoteId
            )
        },
        checkbox = { model -> TaskCheckbox(model) },
        table = { model -> VaultMarkdownTable(model, decorator) },
        paragraph = { model ->
            if (model.text().trim() == VaultMarkdownPreprocess.TODAY_SECTION_MARKER) {
                TodaySectionDivider()
            } else {
                EskerraParagraph(
                    model.content,
                    model.node,
                    model.typography.paragraph,
                    decorator,
                    settings
                )
            }
        },
        heading1 = { Heading(it, it.typography.h1, decorator) },
        heading2 = { Heading(it, it.typography.h2, decorator) },
        heading3 = { Heading(it, it.typography.h3, decorator) },
        heading4 = { Heading(it, it.typography.h4, decorator) },
        heading5 = { Heading(it, it.typography.h5, decorator) },
        heading6 = { Heading(it, it.typography.h6, decorator) },
        setextHeading1 = { Heading(it, it.typography.h1, decorator) },
        setextHeading2 = { Heading(it, it.typography.h2, decorator) }
    )
}

@Composable
private fun Heading(model: MarkdownComponentModel, style: TextStyle, decorator: TokenDecorator) {
    val text = model.node.children.firstOrNull {
        it.type == MarkdownTokenTypes.ATX_CONTENT || it.type == MarkdownTokenTypes.SETEXT_CONTENT
    } ?: return
    EskerraText(
        model.content,
        model.node,
        style,
        decorator,
        modifier = Modifier.semantics { heading() },
        textNode = text
    )
}

private fun MarkdownComponentModel.text(): String =
    content.substring(node.startOffset, node.endOffset)

/** Read-only state of a `[ ]` / `[x]` task item. */
@Composable
private fun TaskCheckbox(model: MarkdownComponentModel) {
    Checkbox(
        checked = model.text().contains("[x]", ignoreCase = true),
        onCheckedChange = null,
        modifier = Modifier.padding(top = 2.dp, end = 8.dp).size(20.dp)
    )
}

@Composable
private fun TodaySectionDivider() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        DisableSelection {
            Text(text = "•   •   •", color = VaultMarkdownTokens.PercentMuted)
        }
    }
}
