package com.eskerra.go.app

import com.eskerra.go.core.usecase.DeleteNote
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.SaveNote

/** What the editor does with a note; passed down the composition together. */
data class NoteEditing(val load: LoadEditableNote, val save: SaveNote, val delete: DeleteNote)
