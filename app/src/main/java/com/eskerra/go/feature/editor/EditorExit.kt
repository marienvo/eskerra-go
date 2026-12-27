package com.eskerra.go.feature.editor

/** Where the editor leads once it is left, when that is not simply back. */
class EditorExit {
    private var pending: (() -> Unit)? = null

    /** Goes to [destination] after the text is saved or discarded. */
    fun holdFor(destination: () -> Unit) {
        pending = destination
    }

    /** The user stays, or leaves the usual way. */
    fun forget() {
        pending = null
    }

    /** Goes to the held destination; false when there is none. */
    fun proceed(): Boolean {
        val destination = pending ?: return false
        pending = null
        destination()
        return true
    }
}
