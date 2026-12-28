package com.eskerra.go.ui.theme

import androidx.compose.ui.graphics.Color

/** Dark-mode chrome tokens (spec §10). */
object EskerraChromeTokens {
    val HeaderText = Color(0xFFFFFFFF)
    val HeaderInactive = Color(0xB8FFFFFF)
    val ListDivider = Color(0xFF333333)
    val ChromeButtonBorder = Color(0x1FFFFFFF)
    val ModalBackground = Color(0xFF1D1D1D)
    val ModalTitle = Color(0xFFF5F5F5)
    val Subtitle = Color(0xFFB0B0B0)
    val SyncUncertain = Color(0xFFF2C744)
    val SyncActionRequired = Color(0xFFFF5449)

    /** Darker than [SyncActionRequired]: it carries small white digits (contrast 5:1). */
    val InboxBadge = Color(0xFFD32F2F)
}
