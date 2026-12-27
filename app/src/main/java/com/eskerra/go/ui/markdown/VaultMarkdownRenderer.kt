package com.eskerra.go.ui.markdown

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.markdown.SeamlessBlock
import com.eskerra.go.core.markdown.VaultReadonlyLink
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.MarkdownColors
import com.mikepenz.markdown.model.MarkdownTypography
import java.io.File

/** What a tap on a link in vault Markdown can lead to. */
@Immutable
data class VaultLinkActions(
    val onOpenInternalNote: (NoteId) -> Unit,
    val onOpenExternalUrl: (String) -> Unit,
    val onAmbiguousWikiLink: (List<NoteId>, String) -> Unit,
    val onNoteNotFound: (String) -> Unit,
    val onCreateNote: (String) -> Unit
)

/**
 * Draws the [SeamlessBlock]s of one source note. Made once above a lazy list and shared by its
 * items, so that an item scrolling into view only composes its own text.
 */
@Immutable
class VaultMarkdownRenderer internal constructor(
    private val colors: MarkdownColors,
    private val typography: MarkdownTypography,
    private val annotator: MarkdownAnnotator,
    private val components: MarkdownComponents
) {
    @Composable
    fun Block(block: SeamlessBlock, modifier: Modifier = Modifier) {
        VaultMarkdownSegmentContent(
            segment = block.segment,
            colors = colors,
            typography = typography,
            annotator = annotator,
            components = components,
            modifier = modifier.withoutListEnds(block)
        )
    }
}

/**
 * [preserveLineBreaks] renders Markdown soft breaks as visible newlines: Today Hub cells mirror
 * their line-based source.
 */
@Composable
fun rememberVaultMarkdownRenderer(
    registry: NoteRegistry,
    sourceNoteId: NoteId?,
    workspaceRoot: File?,
    actions: VaultLinkActions,
    preserveLineBreaks: Boolean = false
): VaultMarkdownRenderer {
    val currentActions by rememberUpdatedState(actions)
    val colors = markdownColor()
    val typography = vaultMarkdownTypography()
    val components = vaultMarkdownComponents(workspaceRoot, sourceNoteId)
    val theme = MaterialTheme.colorScheme to MaterialTheme.typography
    // The components capture the settings, which are read after the first composition.
    val settings = LocalMarkdownRenderSettings.current
    return remember(registry, sourceNoteId, workspaceRoot, preserveLineBreaks, theme, settings) {
        VaultMarkdownRenderer(
            colors = colors,
            typography = typography,
            annotator = VaultMarkdownAnnotator.build(
                registry,
                VaultReadonlyLink.IndexStatus.READY,
                onLinkTap = { currentActions.follow(it, registry, sourceNoteId) },
                sourceNoteId,
                preserveLineBreaks
            ),
            components = components
        )
    }
}

private fun VaultLinkActions.follow(href: String, registry: NoteRegistry, sourceNoteId: NoteId?) {
    when (val target = VaultReadonlyLink.targetFor(href, registry, sourceNoteId)) {
        is VaultReadonlyLink.LinkTarget.Internal -> onOpenInternalNote(target.noteId)
        is VaultReadonlyLink.LinkTarget.External -> onOpenExternalUrl(target.url)
        is VaultReadonlyLink.LinkTarget.Ambiguous ->
            onAmbiguousWikiLink(target.candidates, target.inner)
        is VaultReadonlyLink.LinkTarget.Missing -> onCreateNote(target.title)
        VaultReadonlyLink.LinkTarget.Unresolved -> onNoteNotFound("Note not found")
    }
}

/** The library's default `markdownPadding`: `block` before every node, `list` around a list. */
private val NodeSpacing = 2.dp
private val ListSpacing = 4.dp

/** Leaves out the space around a list where it was cut, so the parts join up exactly. */
private fun Modifier.withoutListEnds(block: SeamlessBlock): Modifier =
    if (!block.continuesList && !block.listContinues) {
        this
    } else {
        layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val top =
                if (block.continuesList) NodeSpacing.roundToPx() + ListSpacing.roundToPx() else 0
            val bottom = if (block.listContinues) ListSpacing.roundToPx() else 0
            layout(placeable.width, (placeable.height - top - bottom).coerceAtLeast(0)) {
                placeable.place(0, -top)
            }
        }
    }
