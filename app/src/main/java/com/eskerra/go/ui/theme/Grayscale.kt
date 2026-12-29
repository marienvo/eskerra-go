package com.eskerra.go.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance

/** The gray that is as bright as this color, so that contrast stays what it was. */
internal fun Color.toGray(): Color {
    val linear = luminance()
    val gray = Color(linear, linear, linear, 1f, ColorSpaces.LinearSrgb)
        .convert(ColorSpaces.Srgb)
    return Color(gray.red, gray.red, gray.red, alpha)
}

/**
 * Takes the color out of every Material role but the error ones: color is for links and for what
 * tells something, such as a problem or a dot. Those have tokens of their own.
 */
internal fun ColorScheme.toGrayscale(): ColorScheme = copy(
    primary = primary.toGray(),
    onPrimary = onPrimary.toGray(),
    primaryContainer = primaryContainer.toGray(),
    onPrimaryContainer = onPrimaryContainer.toGray(),
    inversePrimary = inversePrimary.toGray(),
    secondary = secondary.toGray(),
    onSecondary = onSecondary.toGray(),
    secondaryContainer = secondaryContainer.toGray(),
    onSecondaryContainer = onSecondaryContainer.toGray(),
    tertiary = tertiary.toGray(),
    onTertiary = onTertiary.toGray(),
    tertiaryContainer = tertiaryContainer.toGray(),
    onTertiaryContainer = onTertiaryContainer.toGray(),
    background = background.toGray(),
    onBackground = onBackground.toGray(),
    surface = surface.toGray(),
    onSurface = onSurface.toGray(),
    surfaceVariant = surfaceVariant.toGray(),
    onSurfaceVariant = onSurfaceVariant.toGray(),
    surfaceTint = surfaceTint.toGray(),
    inverseSurface = inverseSurface.toGray(),
    inverseOnSurface = inverseOnSurface.toGray(),
    outline = outline.toGray(),
    outlineVariant = outlineVariant.toGray(),
    surfaceBright = surfaceBright.toGray(),
    surfaceDim = surfaceDim.toGray(),
    surfaceContainer = surfaceContainer.toGray(),
    surfaceContainerHigh = surfaceContainerHigh.toGray(),
    surfaceContainerHighest = surfaceContainerHighest.toGray(),
    surfaceContainerLow = surfaceContainerLow.toGray(),
    surfaceContainerLowest = surfaceContainerLowest.toGray()
)
