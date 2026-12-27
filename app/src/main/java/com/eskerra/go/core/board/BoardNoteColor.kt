package com.eskerra.go.core.board

import com.eskerra.go.core.inbox.InboxYamlFrontmatter
import org.yaml.snakeyaml.nodes.ScalarNode
import org.yaml.snakeyaml.nodes.Tag

/** The tint of a Board card. Mirrors `packages/eskerra-core/src/markdown/boardNoteColor.ts`. */
enum class BoardNoteColor {
    SAND,
    CLAY,
    BLUSH,
    ROSE,
    MAUVE,
    LILAC,
    PERIWINKLE,
    SKY,
    MIST,
    SAGE,
    MOSS,
    CITRON,
    HONEY,
    APRICOT,
    STONE,
    SLATE;

    companion object {
        /** The frontmatter `color` of a note; null when it is absent, unknown or malformed. */
        fun parse(markdown: String): BoardNoteColor? = runCatching {
            val pairs = InboxYamlFrontmatter.parse(markdown)?.node?.value.orEmpty()
            val value = pairs.firstOrNull { (it.keyNode as? ScalarNode)?.value == "color" }
                ?.valueNode as? ScalarNode
            val key = value?.takeIf { it.tag == Tag.STR }?.value?.trim()
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) }
        }.getOrNull()
    }
}
