package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import java.time.ZoneId

/** A dated-folder note that still waits to be read. */
data class UnreadDatedNote(val folder: String, val note: NoteSummary)

/** One row of the inbox. The sort fields are known before first paint, so rows never move. */
sealed interface InboxEntry {
    val noteId: NoteId
    val sortMillis: Long?
    val sortTitle: String

    /** Identity for selection; stable while the note is edited elsewhere. */
    val key: String

    /** Position within a note, for rows that share a time, title and path. */
    val ordinal: Int get() = 0

    data class Note(val note: NoteSummary) : InboxEntry {
        override val noteId get() = note.id
        override val sortMillis get() = note.changedAtEpochMillis.takeIf { it > 0L }
        override val sortTitle get() = note.fileName
        override val key get() = "note:${note.id.value}"
    }

    data class DatedNote(val note: NoteSummary, val folder: String) : InboxEntry {
        override val noteId get() = note.id
        override val sortMillis get() = note.changedAtEpochMillis.takeIf { it > 0L }
        override val sortTitle get() = note.fileName
        override val key get() = "dated-note:${note.id.value}"
    }

    /** An action or a due reminder: a line in any note of the vault. */
    data class Token(
        override val noteId: NoteId,
        val token: NoteToken,
        override val sortMillis: Long?
    ) : InboxEntry {
        override val sortTitle get() = token.display
        override val ordinal get() = token.position
        override val key get() =
            "${token.kind}:${noteId.value}#${token.text}#${token.anchor}#${token.ordinal}"
    }
}

/** What decides which entries the shown Noteflow holds. */
data class InboxScope(
    val hubFolder: String = "",
    val datedNotes: List<UnreadDatedNote> = emptyList(),
    /** Folders of all Noteflows; null while unknown, which holds reminders back. */
    val noteflowFolders: List<String>? = null
) {
    /** Commit times arrive after the hub was loaded; [registry] may know them already. */
    fun withCommitTimes(registry: NoteRegistry?): InboxScope {
        val undated = datedNotes.filter { it.note.committedAtEpochMillis == 0L }
            .mapTo(mutableSetOf()) { it.note.id }
        if (registry == null || undated.isEmpty()) return this
        val known = registry.notes.filter { it.id in undated }.associateBy { it.id }
        return copy(
            datedNotes = datedNotes.map { dated ->
                known[dated.note.id]?.takeIf { it.isSameRevisionAs(dated.note) }
                    ?.let { dated.copy(note = it) } ?: dated
            }
        )
    }
}

/** The single definition of what is in an inbox. Mirrors Studio's `projectInboxEntries.ts`. */
object ProjectInboxEntries {

    private val order = Comparator<InboxEntry> { a, b ->
        compareValues(a.sortMillis, b.sortMillis)
            .orElse { NaturalOrder.compare(a.sortTitle, b.sortTitle) }
            .orElse { NaturalOrder.compare(a.noteId.value, b.noteId.value) }
            .orElse { a.ordinal.compareTo(b.ordinal) }
    }

    fun project(
        notes: List<NoteSummary>,
        scope: InboxScope,
        nowEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<InboxEntry> {
        val inbox = notes.filter {
            it.isInbox &&
                InboxNotePath.inboxHubFolderOf(it.id.value) == scope.hubFolder &&
                it.snoozedUntilEpochMillis <= nowEpochMillis
        }.map { InboxEntry.Note(it) }
        // From [notes], which follow a write at once; the scope waits for the hub to load again.
        val snoozed = notes.filter { it.snoozedUntilEpochMillis > nowEpochMillis }
            .mapTo(HashSet()) { it.id }
        val dated = scope.datedNotes.filter { it.note.id !in snoozed }
            .map { InboxEntry.DatedNote(it.note, it.folder) }
        return (inbox + dated + tokens(notes, scope, nowEpochMillis, zone)).sortedWith(order)
    }

    /** The next moment at which time alone changes the list. */
    fun nextChange(
        notes: List<NoteSummary>,
        nowEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? = notes.asSequence()
        .flatMap { note ->
            note.tokens.asSequence()
                .filter { it.kind == NoteToken.Kind.REMINDER }
                .mapNotNull { NoteTokens.dueMillis(it, zone) } +
                note.snoozedUntilEpochMillis
        }
        .filter { it > nowEpochMillis }
        .minOrNull()

    private fun tokens(
        notes: List<NoteSummary>,
        scope: InboxScope,
        now: Long,
        zone: ZoneId
    ): List<InboxEntry.Token> {
        val slug = NoteTokens.workspaceSlug(scope.hubFolder.substringAfterLast('/'))
        return notes.flatMap { note ->
            val ownsReminders = scope.noteflowFolders?.let { folders ->
                val owner = folders.filter { isIn(note.id, it) }.maxByOrNull { it.length }
                owner == null || owner == scope.hubFolder
            } ?: false
            note.tokens.mapNotNull { token ->
                val due = NoteTokens.dueMillis(token, zone)
                val shown = when (token.kind) {
                    NoteToken.Kind.ACTION -> token.slug == slug
                    NoteToken.Kind.REMINDER -> ownsReminders && due != null && due <= now
                }
                if (shown) InboxEntry.Token(note.id, token, due) else null
            }
        }
    }

    private fun isIn(noteId: NoteId, folder: String): Boolean =
        folder.isEmpty() || noteId.value.startsWith("$folder/")

    private inline fun Int.orElse(next: () -> Int): Int = if (this != 0) this else next()
}
