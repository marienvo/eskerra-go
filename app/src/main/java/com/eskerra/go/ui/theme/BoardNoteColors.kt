package com.eskerra.go.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.eskerra.go.core.board.BoardNoteColor

/**
 * Board card colors for the dark theme. Each has the hue of its light counterpart in Studio's
 * `packages/eskerra-tokens/src/boardNoteColors.ts`, all at one lightness (OKLCH 0.36), so that the
 * same light text reads well on every card.
 */
object BoardNoteColors {
    data class Card(val background: Color, val title: Color, val secondary: Color)

    private const val SECONDARY_TINT = 0.28f

    private val Plain = Card(
        background = DarkSurfaceContainerHigh,
        title = EskerraChromeTokens.ModalTitle,
        secondary = EskerraChromeTokens.Subtitle
    )

    fun card(color: BoardNoteColor?): Card {
        val fill = fill(color ?: return Plain)
        return Card(fill, Plain.title, lerp(Plain.title, fill, SECONDARY_TINT))
    }

    private fun fill(color: BoardNoteColor): Color = when (color) {
        BoardNoteColor.SAND -> Color(0xFF483B23)
        BoardNoteColor.CLAY -> Color(0xFF523526)
        BoardNoteColor.BLUSH -> Color(0xFF592F32)
        BoardNoteColor.ROSE -> Color(0xFF542F44)
        BoardNoteColor.MAUVE -> Color(0xFF4D314F)
        BoardNoteColor.LILAC -> Color(0xFF413659)
        BoardNoteColor.PERIWINKLE -> Color(0xFF303C5C)
        BoardNoteColor.SKY -> Color(0xFF214157)
        BoardNoteColor.MIST -> Color(0xFF174545)
        BoardNoteColor.SAGE -> Color(0xFF284529)
        BoardNoteColor.MOSS -> Color(0xFF32441F)
        BoardNoteColor.CITRON -> Color(0xFF413F14)
        BoardNoteColor.HONEY -> Color(0xFF493C11)
        BoardNoteColor.APRICOT -> Color(0xFF553519)
        BoardNoteColor.STONE -> Color(0xFF3E3D38)
        BoardNoteColor.SLATE -> Color(0xFF343F48)
    }
}
