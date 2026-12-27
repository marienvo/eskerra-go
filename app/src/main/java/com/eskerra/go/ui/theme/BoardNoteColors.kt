package com.eskerra.go.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.eskerra.go.core.board.BoardNoteColor

/** Board card colors, from Studio's `packages/eskerra-tokens/src/boardNoteColors.ts`. */
object BoardNoteColors {
    data class Card(val background: Color, val title: Color, val secondary: Color)

    private val TintedText = Color(0xFF111418)
    private const val SECONDARY_TINT = 0.28f

    private val Plain = Card(
        background = DarkSurfaceContainerHigh,
        title = EskerraChromeTokens.ModalTitle,
        secondary = EskerraChromeTokens.Subtitle
    )

    fun card(color: BoardNoteColor?): Card {
        val fill = fill(color ?: return Plain)
        return Card(fill, TintedText, lerp(TintedText, fill, SECONDARY_TINT))
    }

    private fun fill(color: BoardNoteColor): Color = when (color) {
        BoardNoteColor.SAND -> Color(0xFFF1E4CD)
        BoardNoteColor.CLAY -> Color(0xFFEED1C2)
        BoardNoteColor.BLUSH -> Color(0xFFFCD0D1)
        BoardNoteColor.ROSE -> Color(0xFFFAC9E2)
        BoardNoteColor.MAUVE -> Color(0xFFEACCEC)
        BoardNoteColor.LILAC -> Color(0xFFDDD1FB)
        BoardNoteColor.PERIWINKLE -> Color(0xFFCDDAFA)
        BoardNoteColor.SKY -> Color(0xFFC6E3F9)
        BoardNoteColor.MIST -> Color(0xFFC6ECEB)
        BoardNoteColor.SAGE -> Color(0xFFCEEACE)
        BoardNoteColor.MOSS -> Color(0xFFD4EAC0)
        BoardNoteColor.CITRON -> Color(0xFFEBEAB2)
        BoardNoteColor.HONEY -> Color(0xFFF8E5AC)
        BoardNoteColor.APRICOT -> Color(0xFFFED6B7)
        BoardNoteColor.STONE -> Color(0xFFDFDFD9)
        BoardNoteColor.SLATE -> Color(0xFFD3DEE7)
    }
}
