package com.eskerra.go.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Size of the buttons inside the compose pill. */
internal val ControlSize = 40.dp

/** The way into search: a round sibling of the pill, so it cannot read as field decoration. */
@Composable
internal fun ShellSearchButton(size: Dp, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(size),
        shape = CircleShape,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Search, contentDescription = "Search")
        }
    }
}

@Composable
internal fun ShellSearchCloseButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(ControlSize)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
    }
}

@Composable
internal fun ShellSearchClearButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(ControlSize)) {
        Icon(Icons.Filled.Close, contentDescription = "Clear search")
    }
}

@Composable
internal fun ShellSaveNoteButton(isSaving: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        modifier = Modifier.size(ControlSize),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Save note")
        }
    }
}
