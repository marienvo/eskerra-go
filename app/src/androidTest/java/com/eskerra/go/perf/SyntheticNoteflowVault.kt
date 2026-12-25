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

    /** Noteflows of many screens: plain bullet lists, and shapes that are hard to split up. */
    const val LONG_LISTS = "Lists"
    const val LONG_MIXED = "Mixed"
    const val LONG_LINES = 150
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
        (hubs + LONG_LISTS + LONG_MIXED).forEachIndexed { index, hub ->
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
                    write(
                        root,
                        "$hub/$folder/$date.md",
                        "# $hub $folder $date\n\n${entry(hub, day)}"
                    )
                }
            }
        }
    }

    /** The dated notes of [LONG_LISTS] are as long as its columns: the reader as a reference. */
    private fun entry(hub: String, day: Int) =
        if (hub == LONG_LISTS) bullets(hub, 0, LONG_LINES * 3) else "Entry $day."

    private fun cell(hub: String, column: Int) = when (hub) {
        LONG_LISTS -> "**$hub** column $column\n\n" + bullets(hub, column, LONG_LINES)
        LONG_MIXED -> mixedCell(column)
        else -> shortCell(hub, column)
    }

    private fun bullets(hub: String, column: Int, count: Int) = (0 until count)
        .joinToString("\n") { "- item $it for [[Note ${it + column}]] in *$hub*" }

    private fun mixedCell(column: Int) = when (column) {
        0 -> MIXED_INTRO + (1..LONG_LINES).joinToString("\n") { "$it. step $it of [[Note $it]]" }
        1 -> (0 until LONG_LINES / 10).joinToString("\n") { parent ->
            "- parent $parent\n" +
                (0 until 9).joinToString("\n") { "  - child $it with [[Note $it]]" }
        }
        else -> (0 until LONG_LINES).joinToString("\n") { "line $it about [[Note $it]]" }
    }

    private fun shortCell(hub: String, column: Int) = buildString {
        appendLine("**$hub** column $column")
        appendLine()
        repeat(4 + hub.length % 3) {
            appendLine("- item $it for [[Note ${it + column}]] in *$hub*")
        }
    }

    private fun write(root: File, path: String, text: String) =
        File(root, path).apply { parentFile!!.mkdirs() }.writeText(text)

    private val MIXED_INTRO = """
        ## Heading

        A paragraph with **bold** text.

        > [!note] A callout
        > with a body

        | A | B |
        | --- | --- |
        | 1 | 2 |


    """.trimIndent()

    private const val DELIMITER = "\n\n::today-section::\n\n"
}
