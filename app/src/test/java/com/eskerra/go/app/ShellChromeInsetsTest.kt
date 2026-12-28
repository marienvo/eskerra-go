package com.eskerra.go.app

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ShellChromeInsetsTest {
    @Test
    fun calculateShellChromeInsets_withoutBottomChrome_usesSystemBarsOnly() {
        val insets = calculateShellChromeInsets(
            statusBarTop = 24.dp,
            navigationBarBottom = 48.dp
        )

        assertEquals(ShellTopChromeHeight + 24.dp, insets.top)
        assertEquals(48.dp, insets.bottom)
    }

    @Test
    fun calculateShellChromeInsets_withZeroSystemBars_hasTopChromeOnly() {
        val insets = calculateShellChromeInsets(
            statusBarTop = 0.dp,
            navigationBarBottom = 0.dp
        )

        assertEquals(ShellTopChromeHeight, insets.top)
        assertEquals(0.dp, insets.bottom)
    }

    @Test
    fun calculateShellChromeInsets_withNewNoteInput_addsInputHeight() {
        val insets = calculateShellChromeInsets(
            statusBarTop = 0.dp,
            navigationBarBottom = 0.dp,
            newNoteInputVisible = true
        )

        assertEquals(ShellTopChromeHeight, insets.top)
        assertEquals(ShellNewNoteInputHeight, insets.bottom)
    }

    @Test
    fun calculateShellChromeInsets_stacksInputOnTabBar() {
        val insets = calculateShellChromeInsets(
            statusBarTop = 0.dp,
            navigationBarBottom = 24.dp,
            newNoteInputVisible = true,
            bottomBarHeight = 72.dp
        )

        assertEquals(24.dp + 72.dp + ShellNewNoteInputHeight, insets.bottom)
    }

    @Test
    fun bottomBar_growsOnlyForLabelsThatNeedIt() {
        assertEquals(72.dp, shellBottomBarHeight(labelHeight = 16.dp))
        assertEquals(80.dp, shellBottomBarHeight(labelHeight = 32.dp))
    }

    @Test
    fun shellChromeCenterFromStatusBar_isButtonTopPlusHalfButtonHeight() {
        assertEquals(
            ShellChromeButtonTop + ShellChromeButtonSize / 2,
            ShellChromeCenterFromStatusBar
        )
        assertEquals(29.dp, ShellChromeCenterFromStatusBar)
    }
}
