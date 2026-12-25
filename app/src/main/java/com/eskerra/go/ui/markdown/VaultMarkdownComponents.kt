package com.eskerra.go.ui.markdown

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.markdown.VaultMarkdownPreprocess
import com.eskerra.go.core.model.NoteId
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownParagraph
import java.io.File

/** Shared markdown component overrides for the vault read-only renderer (spec §8 + §13 images). */
@Composable
fun vaultMarkdownComponents(workspaceRoot: File?, sourceNoteId: NoteId?): MarkdownComponents =
    markdownComponents(
        image = { model ->
            VaultMarkdownImage(
                model = model,
                workspaceRoot = workspaceRoot,
                sourceNoteId = sourceNoteId
            )
        },
        checkbox = { model -> TaskCheckbox(model) },
        paragraph = { model ->
            if (model.text().trim() == VaultMarkdownPreprocess.TODAY_SECTION_MARKER) {
                TodaySectionDivider()
            } else {
                MarkdownParagraph(model.content, model.node, style = model.typography.paragraph)
            }
        }
    )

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
        Text(text = "•   •   •", color = VaultMarkdownTokens.PercentMuted)
    }
}
