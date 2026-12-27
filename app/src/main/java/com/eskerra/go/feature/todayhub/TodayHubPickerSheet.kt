package com.eskerra.go.feature.todayhub

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.TodayHubRef
import com.eskerra.go.ui.markdown.VaultMarkdownTokens
import com.eskerra.go.ui.theme.EskerraChromeTokens

/**
 * Bottom sheet that lets the user pick the active noteflow (spec §11.1) or open a Board. Lists
 * each one's label and vault-relative path. Without Boards it has no section titles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayHubPickerSheet(
    hubs: List<TodayHubRef>,
    activeHubId: NoteId?,
    boards: List<BoardRef>,
    onPickHub: (NoteId) -> Unit,
    onPickBoard: (BoardRef) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = EskerraChromeTokens.ModalBackground
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            if (hubs.isNotEmpty()) {
                SectionTitle(if (boards.isEmpty()) "Choose a hub" else "Noteflows")
            }
            hubs.forEachIndexed { index, hub ->
                PickerRow(
                    label = hub.folderLabel,
                    path = hub.noteId.value,
                    isActive = hub.noteId == activeHubId,
                    divided = index > 0,
                    onClick = { onPickHub(hub.noteId) }
                )
            }
            if (boards.isNotEmpty()) {
                SectionTitle("Boards")
            }
            boards.forEachIndexed { index, board ->
                PickerRow(
                    label = board.name,
                    path = board.directory.takeIf { it != board.name },
                    isActive = false,
                    divided = index > 0,
                    onClick = { onPickBoard(board) }
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = EskerraChromeTokens.ModalTitle,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
    )
}

@Composable
private fun PickerRow(
    label: String,
    path: String?,
    isActive: Boolean,
    divided: Boolean,
    onClick: () -> Unit
) {
    if (divided) {
        HorizontalDivider(
            color = EskerraChromeTokens.ListDivider,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            color = if (isActive) {
                VaultMarkdownTokens.ExternalSite
            } else {
                EskerraChromeTokens.ModalTitle
            },
            fontSize = 15.sp,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
        )
        if (path != null) {
            Text(
                text = path,
                color = EskerraChromeTokens.Subtitle,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
