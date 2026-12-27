package com.eskerra.go.ui.selection

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class SelectedTextTest {

    private fun block(text: String, inList: Boolean = false) =
        AnnotatedString(text).asSelectionBlock(inList)

    private fun joined(vararg parts: AnnotatedString) =
        selectedPlainText(buildAnnotatedString { parts.forEach(::append) })

    @Test
    fun paragraphsAreSeparatedByABlankLine() {
        assertEquals("One\n\nTwo", joined(block("One"), block("Two")))
    }

    @Test
    fun listItemsAreSeparateLinesWithoutTheirMarkers() {
        val bullet = AnnotatedString("• ")
        val number = AnnotatedString("2. ")

        assertEquals(
            "Intro\n\nOne\nTwo",
            joined(block("Intro"), bullet, block("One", true), number, block("Two", true))
        )
    }

    @Test
    fun aPartialSelectionKeepsOnlyWhatWasSelected() {
        val text = block("Hello world").subSequence(6, 11) + block("Second").subSequence(0, 3)

        assertEquals("world\n\nSec", selectedPlainText(text))
    }

    @Test
    fun aShortenedUrlIsCopiedWholeOnlyWhenAllOfItIsSelected() {
        val url = "https://github.com/someone/a-rather-long-repository"
        val text = buildAnnotatedString {
            append("see ")
            pushStringAnnotation(SELECTION_URL_TAG, url)
            append("github.com/someone/…")
            pop()
        }.asSelectionBlock()

        assertEquals("see $url", selectedPlainText(text))
        assertEquals("see github", selectedPlainText(text.subSequence(0, 10)))
    }

    @Test
    fun unmarkedTextIsKeptApartAndImagePlaceholdersDropped() {
        assertEquals(
            "Title\n\nBody",
            joined(AnnotatedString("Title"), block("Body\uFFFD"))
        )
    }
}
