package com.eskerra.go.perf

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.todayhub.TodayHubFrontmatter
import com.eskerra.go.core.todayhub.TodayHubNavigation
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn

/** Generated vault for [NoteflowSwitchFlickerTest]: several noteflows plus archive notes. */
internal object SyntheticNoteflowVault {
    val hubs = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo")
    private const val ARCHIVE_NOTES = 1200
    private const val DATED_NOTES = 20

    val config = WorkspaceConfig(
        name = "Flicker",
        relativePath = WorkspacePaths.DEFAULT_RELATIVE_PATH,
        remoteUri = null,
        branch = "main",
        setupCompletedAtEpochMs = 1L
    )

    fun flowPath(hub: String) = "$hub/.flow"

    fun create(filesDir: File) {
        val root = File(filesDir, config.relativePath)
        root.deleteRecursively()
        check(root.mkdirs())
        JGitWorkspaceRepository().initOrOpen(root).getOrThrow()
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val week = TodayHubNavigation.currentWeekStem(today, TodayHubFrontmatter.StartDay.MONDAY)
        repeat(ARCHIVE_NOTES) { index ->
            write(root, "Archive/${index % 40}/Note $index.md", "# Note $index\n\nBody $index.")
        }
        hubs.forEachIndexed { index, hub ->
            write(
                root,
                flowPath(hub),
                """{"version":1,"title":"$hub flow","links":["[[Note $index]]","[[Note ${index + 9}]]"],
                "settings":{"start":"monday","columns":["Tasks","Later"]}}"""
            )
            write(root, "$hub/$week.md", (0..2).joinToString(DELIMITER) { cell(hub, it) })
            // A different number of inbox notes per hub, so a late inbox shifts the layout.
            repeat(index % 3) { write(root, "$hub/Inbox/$hub $it.md", "# $hub inbox $it\n\nBody") }
            listOf("Daily", "Journal").forEach { folder ->
                repeat(DATED_NOTES) { day ->
                    val date = today.minus(day, DateTimeUnit.DAY)
                    write(root, "$hub/$folder/$date.md", "# $hub $folder $date\n\nEntry $day.")
                }
            }
        }
    }

    private fun cell(hub: String, column: Int) = buildString {
        appendLine("**$hub** column $column")
        appendLine()
        repeat(4 + hub.length % 3) {
            appendLine("- item $it for [[Note ${it + column}]] in *$hub*")
        }
    }

    private fun write(root: File, path: String, text: String) =
        File(root, path).apply { parentFile!!.mkdirs() }.writeText(text)

    private const val DELIMITER = "\n\n::today-section::\n\n"
}
