package com.eskerra.go.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.eskerra.go.ui.selection.asSelectionBlock
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.elements.MarkdownText
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

/** The library's text block with Eskerra's token pills applied to the finished string. */
@Composable
internal fun EskerraText(
    content: String,
    node: ASTNode,
    style: TextStyle,
    decorator: TokenDecorator,
    modifier: Modifier = Modifier,
    textNode: ASTNode = node
) {
    val settings = annotatorSettings()
    val built = buildAnnotatedString {
        pushStyle(style.toSpanStyle())
        buildMarkdownAnnotatedString(content, textNode, settings)
        pop()
    }
    val codeStyles = setOf<SpanStyle>(settings.codeSpanStyle, VaultMarkdownTokens.NestedCodeStyle)
    MarkdownText(
        decorator.decorate(built, content, node, codeStyles).asSelectionBlock(node.isInListItem()),
        modifier = modifier,
        style = style
    )
}

private fun ASTNode.isInListItem(): Boolean =
    generateSequence(this) { it.parent }.any { it.type == MarkdownElementTypes.LIST_ITEM }
