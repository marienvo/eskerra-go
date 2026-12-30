package com.eskerra.go.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppShellInputStateTest {

    @Test
    fun noteMode_exposesDraftAndNoteCallbacks() {
        var changedDraft: String? = null
        var saveCount = 0
        var requestedSearchMode: Boolean? = null
        val presentation = buildShellInputPresentation(
            searchMode = false,
            searchQuery = "ignored",
            newNoteInputState = newNoteState(
                draft = "Draft",
                onDraftChange = { changedDraft = it },
                onSave = { saveCount++ }
            ),
            onSearchModeChange = { requestedSearchMode = it },
            onSearchQueryChange = { error("Search callback should not be exposed") }
        )

        assertFalse(presentation.searchMode)
        assertEquals("Draft", presentation.value)
        assertTrue(presentation.submitEnabled)
        assertFalse(presentation.isSaving)
        assertEquals("Draft error", presentation.errorMessage)

        presentation.onValueChange("Updated")
        presentation.onSubmit()
        presentation.onSearchModeChange(true)

        assertEquals("Updated", changedDraft)
        assertEquals(1, saveCount)
        assertEquals(true, requestedSearchMode)
    }

    @Test
    fun searchMode_exposesQueryAndSearchCallbacks() {
        var changedQuery: String? = null
        val presentation = buildShellInputPresentation(
            searchMode = true,
            searchQuery = "meeting notes",
            newNoteInputState = newNoteState(
                onDraftChange = { error("Note callback should not be exposed") },
                onSave = { error("Note callback should not be exposed") }
            ),
            onSearchModeChange = {},
            onSearchQueryChange = { changedQuery = it }
        )

        assertTrue(presentation.searchMode)
        assertEquals("meeting notes", presentation.value)
        assertFalse(presentation.submitEnabled)
        assertFalse(presentation.isSaving)
        assertNull(presentation.errorMessage)

        presentation.onValueChange("updated query")
        presentation.onSubmit()

        assertEquals("updated query", changedQuery)
    }

    @Test
    fun submitIsDisabled_forSavingNote() {
        val savingNote = buildShellInputPresentation(
            searchMode = false,
            searchQuery = "",
            newNoteInputState = newNoteState(isSaving = true),
            onSearchModeChange = {},
            onSearchQueryChange = {}
        )

        assertFalse(savingNote.submitEnabled)
    }

    @Test
    fun eachModeSeesOnlyItsOwnFieldSignal() {
        val noteSignal = ShellFieldSignal.ReleaseFocus(token = 7L)
        val searchSignal = ShellFieldSignal.FocusAndSelectAll(token = 1L)
        var noteHandled = 0
        var searchHandled = 0
        fun presentation(searchMode: Boolean) = buildShellInputPresentation(
            searchMode = searchMode,
            searchQuery = "query",
            newNoteInputState = newNoteState(
                fieldSignal = noteSignal,
                onFieldSignalHandled = { noteHandled++ }
            ),
            onSearchModeChange = {},
            onSearchQueryChange = {},
            searchSignal = searchSignal,
            onSearchSignalHandled = { searchHandled++ }
        )

        val noteMode = presentation(searchMode = false)
        val searchMode = presentation(searchMode = true)
        noteMode.onFieldSignalHandled()
        searchMode.onFieldSignalHandled()

        assertEquals(noteSignal, noteMode.fieldSignal)
        assertEquals(searchSignal, searchMode.fieldSignal)
        assertEquals(1, noteHandled)
        assertEquals(1, searchHandled)
    }

    @Test
    fun onlyNoteModeOffersClearAndUndo() {
        var cleared = 0
        var undone = 0
        fun presentation(searchMode: Boolean) = buildShellInputPresentation(
            searchMode = searchMode,
            searchQuery = "",
            newNoteInputState = newNoteState().copy(
                canUndoClear = true,
                onClear = { cleared++ },
                onUndoClear = { undone++ }
            ),
            onSearchModeChange = {},
            onSearchQueryChange = {}
        )

        listOf(presentation(searchMode = false), presentation(searchMode = true)).forEach {
            it.onClear()
            it.onUndoClear()
        }

        assertTrue(presentation(searchMode = false).canUndoClear)
        assertFalse(presentation(searchMode = true).canUndoClear)
        assertEquals(1, cleared)
        assertEquals(1, undone)
    }

    private fun newNoteState(
        draft: String = "",
        isSaving: Boolean = false,
        onDraftChange: (String) -> Unit = {},
        onSave: () -> Unit = {},
        fieldSignal: ShellFieldSignal? = null,
        onFieldSignalHandled: () -> Unit = {}
    ) = ShellNewNoteInputState(
        draft = draft,
        canSave = true,
        isSaving = isSaving,
        errorMessage = "Draft error",
        onDraftChange = onDraftChange,
        onSave = onSave,
        fieldSignal = fieldSignal,
        onFieldSignalHandled = onFieldSignalHandled
    )
}
