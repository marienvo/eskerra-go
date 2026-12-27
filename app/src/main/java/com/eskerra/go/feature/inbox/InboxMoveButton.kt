package com.eskerra.go.feature.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eskerra.go.ui.theme.EskerraChromeTokens

/** Another Noteflow whose inbox can receive notes. */
data class InboxMoveTarget(val hubFolder: String, val label: String)

/** Opens the list of [targets]; renders nothing when there is no other Noteflow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InboxMoveButton(
    targets: List<InboxMoveTarget>,
    enabled: Boolean,
    onTargetSelected: (String) -> Unit
) {
    if (targets.isEmpty()) return
    var picking by remember { mutableStateOf(false) }
    IconButton(onClick = { picking = true }, enabled = enabled) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
            contentDescription = "Move to workspace",
            tint = Color.White
        )
    }
    if (!picking) return
    ModalBottomSheet(
        onDismissRequest = { picking = false },
        containerColor = EskerraChromeTokens.ModalBackground
    ) {
        LazyColumn(modifier = Modifier.navigationBarsPadding()) {
            item {
                Text(
                    text = "Move to workspace",
                    color = EskerraChromeTokens.ModalTitle,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
            items(targets) { target ->
                Text(
                    text = target.label,
                    color = EskerraChromeTokens.ModalTitle,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            picking = false
                            onTargetSelected(target.hubFolder)
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                )
            }
        }
    }
}
