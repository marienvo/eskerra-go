package com.eskerra.go.ui.markdown

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.markdown.CalloutHeader
import com.eskerra.go.core.markdown.EskerraFlavourDescriptor
import com.eskerra.go.ui.selection.asSelectionBlock
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.MarkdownAnnotator
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.parser.MarkdownParser

/** The accent line of a callout card: its type's icon and the title with inline formatting. */
@Composable
internal fun CalloutTitle(
    resolved: CalloutHeader.ResolvedCallout,
    title: String,
    accent: Color,
    annotator: MarkdownAnnotator,
    bottomPadding: Dp
) {
    val text = remember(title, annotator) { inlineMarkdown(title, annotator) }
    Row(
        modifier = Modifier.padding(bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = calloutIcon(resolved.icon),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Text(text = text.asSelectionBlock(), color = accent, fontWeight = FontWeight.SemiBold)
    }
}

/** A title is one line, so it is parsed here; anything that is not a paragraph stays literal. */
private fun inlineMarkdown(source: String, annotator: MarkdownAnnotator): AnnotatedString {
    val root = MarkdownParser(EskerraFlavourDescriptor()).buildMarkdownTreeFromString(source)
    val paragraph = root.children.singleOrNull()
        ?.takeIf { it.type == MarkdownElementTypes.PARAGRAPH }
        ?: return AnnotatedString(source)
    val settings = DefaultAnnotatorSettings(TextLinkStyles(), SpanStyle(), annotator)
    return source.buildMarkdownAnnotatedString(paragraph, TextStyle(), settings)
}

/** Material icons for the ligature names in the shared callout catalog. */
private fun calloutIcon(name: String): ImageVector = when (name) {
    "info" -> Icons.Filled.Info
    "summarize" -> Icons.Filled.Summarize
    "check_circle" -> Icons.Filled.CheckCircle
    "local_fire_department" -> Icons.Filled.LocalFireDepartment
    "check" -> Icons.Filled.Check
    "help_outline" -> Icons.AutoMirrored.Filled.HelpOutline
    "warning" -> Icons.Filled.Warning
    "close" -> Icons.Filled.Close
    "bolt" -> Icons.Filled.Bolt
    "bug_report" -> Icons.Filled.BugReport
    "list" -> Icons.AutoMirrored.Filled.List
    "format_quote" -> Icons.Filled.FormatQuote
    else -> Icons.Filled.Edit
}
