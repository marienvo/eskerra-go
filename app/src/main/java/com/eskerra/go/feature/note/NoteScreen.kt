package com.eskerra.go.feature.note

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellReadingBottomSpace
import com.eskerra.go.app.ShellTopScrimReveal
import com.eskerra.go.app.scrolledFromTopPx
import com.eskerra.go.core.markdown.LazyNoteBlocks
import com.eskerra.go.core.markdown.PreparedMarkdown
import com.eskerra.go.core.markdown.PreparedSegment
import com.eskerra.go.core.markdown.VaultReadonlyLink
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.todayhub.DatedNoteHeader
import com.eskerra.go.core.todayhub.DatedNoteReadStatus
import com.eskerra.go.data.perf.NoteNavTrace
import com.eskerra.go.feature.todayhub.WorkspaceHeaderSpace
import com.eskerra.go.feature.todayhub.workspaceHeaderTopPadding
import com.eskerra.go.ui.DateNavigationBar
import com.eskerra.go.ui.DatedFolderLinks
import com.eskerra.go.ui.markdown.IndexCard
import com.eskerra.go.ui.markdown.VaultMarkdownAnnotator
import com.eskerra.go.ui.markdown.VaultMarkdownSegmentContent
import com.eskerra.go.ui.markdown.vaultMarkdownComponents
import com.eskerra.go.ui.markdown.vaultMarkdownTypography
import com.eskerra.go.ui.selection.LocalNewInboxNoteFromLink
import com.eskerra.go.ui.selection.NoteSelectionContainer
import com.mikepenz.markdown.m3.markdownColor
import java.io.File
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Stateless read-only note reader. Renders precomputed [NoteReaderUiState] through the shared §8
 * markdown renderer and reports navigation through callbacks only.
 *
 * Back navigation is a floating shell button (see `AppShell`'s `onBack`), not part of this
 * screen's content, so the whole note scrolls underneath it and the hamburger.
 */
@Composable
fun NoteScreen(
    state: NoteReaderUiState,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onOpenInternalNote: (NoteId) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onAmbiguousWikiLink: (List<NoteId>, String) -> Unit,
    onNoteNotFound: (String) -> Unit = {},
    onToggleDatedReadStatus: () -> Unit = {},
    workspaceRoot: File? = null,
    onViewportChanged: (
        visibleStartOffset: Int,
        visibleEndOffset: Int
    ) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state) {
            NoteReaderUiState.Loading -> NoteReaderLoading()
            is NoteReaderUiState.Content -> NoteReaderContent(
                title = state.title,
                path = state.path,
                canEdit = state.canEdit,
                markdown = state.document.content.markdown,
                readStatusMutationInProgress = state.readStatusMutationInProgress,
                readStatusMessage = state.readStatusMessage,
                onToggleDatedReadStatus = onToggleDatedReadStatus,
                preparedBody = state.preparedBody,
                registry = state.document.registry,
                sourceNoteId = state.document.note.id,
                onEdit = onEdit,
                onOpenInternalNote = onOpenInternalNote,
                onOpenExternalUrl = onOpenExternalUrl,
                onAmbiguousWikiLink = onAmbiguousWikiLink,
                onNoteNotFound = onNoteNotFound,
                workspaceRoot = workspaceRoot,
                onViewportChanged = onViewportChanged
            )
            NoteReaderUiState.NotFound -> NoteReaderMessage(
                title = "Note not found",
                body = "This note is not in the workspace.",
                onRetry = null
            )
            NoteReaderUiState.InvalidNoteId -> NoteReaderMessage(
                title = "Invalid note",
                body = "This note path is not valid.",
                onRetry = null
            )
            is NoteReaderUiState.Error -> NoteReaderMessage(
                title = "Could not open note",
                body = state.message,
                onRetry = onRetry
            )
        }
    }
}

@Composable
private fun NoteReaderLoading() {
    // Neutral background: warm opens complete before first composition so this is never seen;
    // cold misses show the theme surface color until Content is ready.
    Box(modifier = Modifier.fillMaxSize().padding(top = workspaceHeaderTopPadding())) {
        WorkspaceHeaderSpace()
    }
}

/**
 * A note's title and body, with Edit below the body for editable notes, all in one [LazyColumn] so
 * they scroll together under the floating back button/hamburger — but only nearby items are
 * composed. [LazyNoteBlocks.split] breaks the pre-parsed body into small segments (splitting a long
 * bullet list into chunks), which is what actually shrinks first-frame cost for a long note: no
 * amount of caching helps once the whole body has to be composed and laid out in one non-lazy
 * `Column`, and that composition cost is the dominant one for a long note
 * (specs/performance/note-switching-logbook.md).
 */
@Composable
private fun NoteReaderContent(
    title: String,
    path: String,
    canEdit: Boolean,
    markdown: String,
    readStatusMutationInProgress: Boolean,
    readStatusMessage: String?,
    onToggleDatedReadStatus: () -> Unit,
    preparedBody: PreparedMarkdown,
    registry: NoteRegistry,
    sourceNoteId: NoteId,
    onEdit: () -> Unit,
    onOpenInternalNote: (NoteId) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onAmbiguousWikiLink: (List<NoteId>, String) -> Unit,
    onNoteNotFound: (String) -> Unit,
    workspaceRoot: File?,
    onViewportChanged: (visibleStartOffset: Int, visibleEndOffset: Int) -> Unit
) {
    val datedHeader = LocalDatedHeader.current
    val chrome = LocalShellChromeInsets.current
    val headerTopPadding = workspaceHeaderTopPadding()
    val listState = rememberLazyListState()
    val blocks = remember(preparedBody) { LazyNoteBlocks.splitWithSourceRanges(preparedBody) }

    // Debug-only: marks the first frame this note's content is actually on screen, so a logcat
    // read can measure composition + layout cost (reader.published -> reader.firstFrame) — the
    // part no cache can shrink. Keyed on sourceNoteId so it fires once per distinct note shown,
    // not on every unrelated recomposition.
    LaunchedEffect(sourceNoteId) {
        withFrameNanos { }
        NoteNavTrace.log("reader.firstFrame", "noteId=${sourceNoteId.value}")
    }
    ShellTopScrimReveal { listState.scrolledFromTopPx() }
    // Reports the visible blocks' original markdown range so prefetch follows actual visible links.
    LaunchedEffect(listState, blocks) {
        if (blocks.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo }
            .distinctUntilChanged()
            .debounce(150)
            .collect { visible ->
                val visibleBlocks = visible
                    .map { it.index - NOTE_READER_HEADER_ITEM_COUNT }
                    .filter { it in blocks.indices }
                    .map(blocks::get)
                if (visibleBlocks.isEmpty()) return@collect
                val start = visibleBlocks.minOf { it.sourceStartOffset }
                val end = visibleBlocks.maxOf { it.sourceEndOffset }
                onViewportChanged(start, end)
            }
    }

    val colors = markdownColor()
    val typography = vaultMarkdownTypography()
    val onCreateNote = LocalNewInboxNoteFromLink.current
    val onLinkTap: (String) -> Unit = { href ->
        when (val target = VaultReadonlyLink.targetFor(href, registry, sourceNoteId)) {
            is VaultReadonlyLink.LinkTarget.Internal -> onOpenInternalNote(target.noteId)
            is VaultReadonlyLink.LinkTarget.External -> onOpenExternalUrl(target.url)
            is VaultReadonlyLink.LinkTarget.Ambiguous ->
                onAmbiguousWikiLink(target.candidates, target.inner)
            is VaultReadonlyLink.LinkTarget.Missing -> onCreateNote(target.title)
            // The reader always opens with a ready registry (see LoadNoteForReading), so there is
            // no loading or failed index to tell apart here.
            VaultReadonlyLink.LinkTarget.Unresolved -> onNoteNotFound("Note not found")
        }
    }
    val annotator = VaultMarkdownAnnotator.build(
        registry,
        VaultReadonlyLink.IndexStatus.READY,
        onLinkTap,
        sourceNoteId,
        preserveLineBreaks = false
    )
    val components = vaultMarkdownComponents(workspaceRoot, sourceNoteId)
    val blankLine = blankLineGap()

    NoteSelectionContainer {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = headerTopPadding,
                bottom = chrome.bottom + ShellReadingBottomSpace,
                start = 32.dp,
                end = 32.dp
            )
        ) {
            item(key = "workspace-header") { DisableSelection { WorkspaceHeaderSpace() } }
            item(key = "title") {
                if (datedHeader != null) {
                    DisableSelection { DatedNoteNavigation(datedHeader, onOpenInternalNote) }
                }
                if (datedHeader != null && DatedNoteReadStatus.hasTitle(markdown)) {
                    DatedNoteTitle(
                        title = DatedNoteReadStatus.displayTitle(markdown) ?: title,
                        isRead = DatedNoteReadStatus.isRead(markdown),
                        isLoading = readStatusMutationInProgress,
                        onToggleReadStatus = onToggleDatedReadStatus
                    )
                    if (readStatusMessage != null) {
                        Text(
                            text = readStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                    )
                }
            }
            itemsIndexed(
                items = blocks,
                key = { index, block -> noteSegmentKey(index, block.segment) }
            ) { _, block ->
                Box(Modifier.padding(top = if (block.blankLineBefore) blankLine else 0.dp)) {
                    VaultMarkdownSegmentContent(
                        segment = block.segment,
                        colors = colors,
                        typography = typography,
                        annotator = annotator,
                        components = components,
                        modifier = Modifier.fillMaxWidth(),
                        indexCard = { segment, line ->
                            IndexCard(segment, registry, onOpenInternalNote, line)
                        }
                    )
                }
            }
            if (canEdit) {
                item(key = "edit") {
                    DisableSelection {
                        Button(
                            onClick = onEdit,
                            modifier = Modifier.padding(bottom = 12.dp)
                        ) {
                            Text("Edit")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DatedNoteNavigation(header: DatedNoteHeader, onOpenNote: (NoteId) -> Unit) {
    Box(Modifier.padding(top = 8.dp)) {
        DatedFolderLinks(header.links, header.current, onOpenNote)
    }
    DateNavigationBar(
        label = header.dateLabel,
        canGoPrev = header.previous != null,
        canGoNext = header.next != null,
        previousDescription = "Previous note",
        nextDescription = "Next note",
        onPrevious = { header.previous?.let(onOpenNote) },
        onNext = { header.next?.let(onOpenNote) }
    )
}

/** One edit-mode line, less the space the renderer already puts above every block. */
@Composable
private fun blankLineGap(): Dp = with(LocalDensity.current) {
    MaterialTheme.typography.bodyLarge.lineHeight.toDp() - RendererBlockSpacing
}

private val RendererBlockSpacing = 2.dp
private const val NOTE_READER_HEADER_ITEM_COUNT = 2

val LocalDatedHeader = staticCompositionLocalOf<DatedNoteHeader?> { null }

private fun noteSegmentKey(index: Int, segment: PreparedSegment): String {
    val offset = (segment as? PreparedSegment.Markdown)
        ?.state
        ?.let { it as? com.mikepenz.markdown.model.State.Success }
        ?.node
        ?.startOffset ?: -1
    return "segment-$index-$offset"
}

@Composable
private fun NoteReaderMessage(title: String, body: String, onRetry: (() -> Unit)?) {
    val chrome = LocalShellChromeInsets.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = workspaceHeaderTopPadding(), bottom = chrome.bottom),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WorkspaceHeaderSpace()
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (onRetry != null) {
            Button(
                onClick = onRetry,
                modifier = Modifier.padding(top = 16.dp)
            ) {
                Text("Retry")
            }
        }
    }
}
