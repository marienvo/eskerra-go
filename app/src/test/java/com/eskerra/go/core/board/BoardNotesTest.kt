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

    private fun arranged(vararg order: String) =
        BoardNotes.arrange(cards, BoardOrder(order.toList())).map { it.stem }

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
    fun withoutAStoredOrderTheLastChangedComesFirst() {
        assertEquals(listOf("one", "three", "two"), arranged())
    }

    @Test
    fun whatTheStoredOrderDoesNotListComesFirst() {
        assertEquals(listOf("one", "three", "two"), arranged("two"))
        assertEquals(listOf("one", "two", "three"), arranged("two", "gone", "three"))
        assertEquals(listOf("two", "three", "one"), arranged("two", "three", "one"))
    }

    @Test
    fun recentKeepsItsOrderAndDropsWhatIsNotOnTheBoard() {
        val opened = listOf("B/two.md", "B/deleted.md", "Other/one.md", "B/one.md").map(::NoteId)

        assertEquals(listOf("two", "one"), BoardNotes.recent(cards, opened).map { it.stem })
    }
}
