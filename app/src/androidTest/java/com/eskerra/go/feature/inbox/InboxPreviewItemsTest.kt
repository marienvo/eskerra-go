package com.eskerra.go.feature.inbox

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.ui.theme.EskerraGoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InboxPreviewItemsTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(InboxPreviewState(count = 5, rows = rows("Second")))
    private val listState = LazyListState()
    private val opened = mutableListOf<String>()

    @Test
    fun showsTheCountAndRowsThatOpen() {
        show()

        compose.onNodeWithText("5").assertIsDisplayed()
        compose.onNodeWithText("Second").performClick()
        compose.onNodeWithText("Inbox").performClick()

        assertEquals(listOf("Second", "inbox"), opened)
    }

    @Test
    fun anEmptyInboxIsOneLine() {
        state = InboxPreviewState(count = 0)
        show()

        compose.onNodeWithText("Inbox").assertIsDisplayed()
        compose.onNodeWithText("0").assertDoesNotExist()
        compose.onNodeWithText("Week 0").assertIsDisplayed()
    }

    @Test
    fun aRowArrivingAboveDoesNotMoveWhatIsBeingRead() {
        show()
        compose.runOnIdle { listState.requestScrollToItem(10) }
        val before = compose.runOnIdle { listState.layoutInfo.visibleItemsInfo.first().key }

        state = InboxPreviewState(count = 6, rows = rows("First", "Second"))

        val after = compose.runOnIdle { listState.layoutInfo.visibleItemsInfo.first().key }
        assertEquals(before, after)
    }

    private fun rows(vararg titles: String) = titles.map { title ->
        InboxEntry.Note(
            NoteSummary(NoteId("Inbox/$title.md"), title, "Body of $title", isInbox = true)
        )
    }

    private fun show() = compose.setContent {
        EskerraGoTheme {
            LazyColumn(state = listState, modifier = Modifier.height(300.dp)) {
                inboxPreviewItems(
                    state = state,
                    sideMargin = 24.dp,
                    onOpenInbox = { opened += "inbox" },
                    onOpenEntry = { opened += (it as InboxEntry.Note).note.title }
                )
                repeat(40) { index ->
                    item(key = "week-$index") { Text("Week $index", Modifier.height(40.dp)) }
                }
            }
        }
    }
}
