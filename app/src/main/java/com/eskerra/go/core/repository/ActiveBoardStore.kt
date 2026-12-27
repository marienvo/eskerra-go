package com.eskerra.go.core.repository

/** Persists the Board that is open as the active workspace, so a cold start reopens it. */
interface ActiveBoardStore {
    /** The Board's directory, or null when the active workspace is a Noteflow. */
    suspend fun readBoard(): String?

    suspend fun saveBoard(directory: String?)
}
