package com.eskerra.go.core.board

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardNotesTest {

    private fun summary(path: String, title: String = path, snippet: String = "") =
        NoteSummary(NoteId(path), title, snippet, isInbox = false)

    private fun card(name: String, title: String, changedAt: Long?, snippet: String = "") =
        BoardNote(summary("B/$name.md", title, snippet), color = null, changedAt)

    private val cards = listOf(
        card("one", "Part 10", 300L, snippet = "about slugs"),
        card("two", "part 2", 100L),
        card("three", "Beans", 200L)
    )

    private fun sorted(sort: BoardSort, order: BoardOrder = BoardOrder()) =
        BoardNotes.sort(cards, sort, order).map { it.stem }

    @Test
    fun onlyDirectMarkdownNotesAreMembers() {
        val registry = NoteRegistry.fromNotes(
            listOf("B/a.md", "B/b.markdown", "B/sub/c.md", "Bb/d.md", "e.md").map { summary(it) }
        )

        assertEquals(
            listOf("B/a.md"),
            BoardNotes.membersOf(registry, "B").map { it.id.value }
        )
        assertEquals(setOf("B", "B/sub", "Bb"), BoardNotes.candidateDirectories(registry))
    }

    @Test
    fun filterLooksAtFileNameTitleAndSnippet() {
        fun found(query: String) = BoardNotes.filter(cards, query).map { it.stem }

        assertEquals(listOf("two"), found("TWO"))
        assertEquals(listOf("three"), found("bean"))
        assertEquals(listOf("one"), found(" slugs "))
        assertEquals(3, found("  ").size)
    }

    @Test
    fun sorts() {
        assertEquals(listOf("three", "two", "one"), sorted(BoardSort.TITLE))
        assertEquals(listOf("one", "three", "two"), sorted(BoardSort.MODIFIED))
        assertEquals(
            listOf("two", "one", "three"),
            sorted(BoardSort.CUSTOM, BoardOrder(listOf("two")))
        )
        assertEquals(listOf("three", "two", "one"), sorted(BoardSort.CUSTOM))
    }
}
