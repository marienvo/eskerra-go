package com.eskerra.go.core.board

import java.text.Collator
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** The card order a marker holds, as file names without `.md`. */
data class BoardOrder(val stems: List<String> = emptyList(), val isUnreadable: Boolean = false)

/** The Board marker file. Mirrors `packages/eskerra-core/src/markdown/boardConfig.ts`. */
object BoardConfig {

    /** The current name first, then the legacy ones, in order of precedence. */
    val MARKER_NAMES = listOf(".board", ".noteboard", ".noteground")

    private val markdownSuffix = Regex("""\.md$""", RegexOption.IGNORE_CASE)

    fun stemOf(fileName: String): String = fileName.replace(markdownSuffix, "")

    /** An empty marker is valid and has no order; anything else must be a version 1 document. */
    fun parse(raw: String): BoardOrder {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return BoardOrder()
        val names = runCatching { customOrder(Json.parseToJsonElement(text)) }.getOrNull()
            ?: return BoardOrder(isUnreadable = true)
        return BoardOrder(names.map(::stemOf))
    }

    private fun customOrder(root: Any): List<String>? {
        val document = root as? JsonObject ?: return null
        val version = document["version"] as? JsonPrimitive ?: return null
        if (version.isString || version.doubleOrNull != 1.0) return null
        val entries = document["customOrder"] as? JsonArray ?: return null
        return entries.map { entry ->
            (entry as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        }
    }

    /** Listed notes in their listed order, then the others by file name. */
    fun <T> arrange(items: List<T>, stems: List<String>, stemOf: (T) -> String): List<T> {
        val byStem = items.associateBy(stemOf)
        val listed = stems.distinct().mapNotNull(byStem::get)
        val placed = stems.toSet()
        val collator = Collator.getInstance(Locale.US).apply { strength = Collator.PRIMARY }
        return listed + items.filter { stemOf(it) !in placed }
            .sortedWith { a, b -> collator.compare(stemOf(a), stemOf(b)) }
    }
}
