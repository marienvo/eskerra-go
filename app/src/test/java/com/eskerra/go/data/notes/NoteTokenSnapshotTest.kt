package com.eskerra.go.data.notes

import com.eskerra.go.core.inbox.NoteTokens
import com.eskerra.go.core.model.GateFingerprint
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteTokenSnapshotTest {

    @Test
    fun tokensSurviveASnapshot() {
        val fingerprint = GateFingerprint("f")
        val note = NoteSummary(
            id = NoteId("a.md"),
            title = "A",
            snippet = "",
            isInbox = false,
            tokens = NoteTokens.scan("say \"hi\" @[w]2026-09-07_1300\nthen @2026-09-08"),
            derivedVersion = 2
        )
        val plain = note.copy(id = NoteId("b.md"), tokens = emptyList())

        val raw = InboxSnapshotCodec.encode(fingerprint, 1L, listOf(note, plain))

        assertEquals(listOf(note, plain), InboxSnapshotCodec.decode(raw, fingerprint))
    }
}
