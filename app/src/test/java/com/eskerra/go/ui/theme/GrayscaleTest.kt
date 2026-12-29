package com.eskerra.go.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class GrayscaleTest {
    @Test
    fun toGray_preservesLuminanceAndAlpha() {
        val sources = listOf(
            Color(0xFFD0BCFF),
            Color(0xFFCCC2DC),
            Color(0xFFEFB8C8),
            Color(0xFF49454F),
            Color(0xFFE6E1E5),
            Color(0x801E1E1E)
        )

        for (source in sources) {
            val gray = source.toGray()
            assertGray(gray)
            assertEquals(source.luminance(), gray.luminance(), LUMINANCE_TOLERANCE)
            assertEquals(source.alpha, gray.alpha, 0f)
        }
    }

    @Test
    fun toGray_leavesAGrayAsItIs() {
        for (gray in listOf(DarkBackground, DarkSurface, DarkSurfaceContainerHigh)) {
            assertEquals(gray.toArgb(), gray.toGray().toArgb())
        }
    }

    @Test
    fun colorSchemes_areGray() {
        for (scheme in listOf(EskerraDarkColorScheme, EskerraLightColorScheme)) {
            neutralRoles(scheme).forEach(::assertGray)
        }
    }

    @Test
    fun raisedSurfaces_areGray() {
        assertGray(EskerraDarkColorScheme.surfaceColorAtElevation(3.dp))
    }

    @Test
    fun errorPalette_keepsItsColor() {
        assertEquals(0xFFF2B8B5.toInt(), EskerraDarkColorScheme.error.toArgb())
        assertEquals(0xFFB3261E.toInt(), EskerraLightColorScheme.error.toArgb())
    }

    private fun assertGray(color: Color) {
        val argb = color.toArgb()
        val red = argb shr 16 and 0xFF
        assertEquals(red, argb shr 8 and 0xFF)
        assertEquals(red, argb and 0xFF)
    }

    private fun neutralRoles(scheme: ColorScheme): List<Color> = listOf(
        scheme.primary,
        scheme.onPrimary,
        scheme.primaryContainer,
        scheme.onPrimaryContainer,
        scheme.inversePrimary,
        scheme.secondary,
        scheme.onSecondary,
        scheme.secondaryContainer,
        scheme.onSecondaryContainer,
        scheme.tertiary,
        scheme.onTertiary,
        scheme.tertiaryContainer,
        scheme.onTertiaryContainer,
        scheme.background,
        scheme.onBackground,
        scheme.surface,
        scheme.onSurface,
        scheme.surfaceVariant,
        scheme.onSurfaceVariant,
        scheme.surfaceTint,
        scheme.inverseSurface,
        scheme.inverseOnSurface,
        scheme.outline,
        scheme.outlineVariant,
        scheme.surfaceBright,
        scheme.surfaceDim,
        scheme.surfaceContainer,
        scheme.surfaceContainerHigh,
        scheme.surfaceContainerHighest,
        scheme.surfaceContainerLow,
        scheme.surfaceContainerLowest
    )

    private companion object {
        /** Half a step of an 8-bit channel, where it is largest: near white. */
        const val LUMINANCE_TOLERANCE = 0.005f
    }
}
