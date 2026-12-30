package com.eskerra.go.feature.editor

import com.eskerra.go.core.model.CreateInboxNoteResult
import com.eskerra.go.core.share.SharePrefill
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CreateInboxNoteViewModelClearTest {

    private val saveResult = CompletableDeferred<Result<CreateInboxNoteResult>>()
    private val viewModel = CreateInboxNoteViewModel(createNote = { saveResult.await() })

    @Before
    fun setUpMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDownMainDispatcher() {
        saveResult.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun undoBringsBackExactlyWhatWasCleared() {
        viewModel.updateDraft(DRAFT)

        viewModel.clearDraft()

        assertEquals("", content().draft)
        assertFalse(content().canSave)

        viewModel.undoClear()

        assertEquals(DRAFT, content().draft)
        assertTrue(content().canSave)
        assertNull(content().clearedDraft)
    }

    @Test
    fun clearingAnEmptyDraftKeepsTheUndo() {
        viewModel.updateDraft(DRAFT)
        viewModel.clearDraft()

        viewModel.clearDraft()

        assertEquals(DRAFT, content().clearedDraft)
    }

    @Test
    fun typingEndsTheUndoAlsoOnceTheFieldIsEmptyAgain() {
        viewModel.updateDraft(DRAFT)
        viewModel.clearDraft()

        viewModel.updateDraft("x")
        viewModel.updateDraft("")
        viewModel.undoClear()

        assertEquals("", content().draft)
        assertNull(content().clearedDraft)
    }

    @Test
    fun aShareEndsTheUndo() {
        viewModel.updateDraft(DRAFT)
        viewModel.clearDraft()

        viewModel.prefillFromShare(share(SharePrefill.Stage.Immediate, "Shared"))
        viewModel.undoClear()

        assertEquals("Shared", content().draft)
        assertNull(content().clearedDraft)
    }

    @Test
    fun aLateShareTitleDoesNotFillAClearedDraft() {
        viewModel.prefillFromShare(share(SharePrefill.Stage.Immediate, "\n\nhttps://example.com"))
        viewModel.clearDraft()

        viewModel.prefillFromShare(
            share(SharePrefill.Stage.TitleUpgrade, "Title\n\nhttps://example.com")
        )

        assertEquals("", content().draft)
        assertEquals("\n\nhttps://example.com", content().clearedDraft)
    }

    @Test
    fun aDraftBeingSavedCannotBeCleared() {
        viewModel.updateDraft(DRAFT)
        viewModel.save()

        viewModel.clearDraft()

        assertTrue(content().isSaving)
        assertEquals(DRAFT, content().draft)
        assertNull(content().clearedDraft)
    }

    @Test
    fun theStoredDraftFollowsClearAndUndo() {
        val drafts = MemoryDraftStore()
        viewModel.useDrafts(drafts)
        viewModel.updateDraft(DRAFT)
        viewModel.persistDraft()
        assertEquals(DRAFT, drafts.stored.values.single().text)

        // Without persistDraft: an empty draft is removed at once.
        viewModel.clearDraft()
        assertTrue(drafts.stored.isEmpty())

        viewModel.undoClear()
        viewModel.persistDraft()
        assertEquals(DRAFT, drafts.stored.values.single().text)
    }

    private fun content() = viewModel.uiState.value as CreateInboxUiState.Content

    private fun share(stage: SharePrefill.Stage, text: String) =
        SharePrefill(token = 1L, stage = stage, text = text, caretOffset = 0)

    private companion object {
        const val DRAFT = "Title\n\n  Body  \n"
    }
}
