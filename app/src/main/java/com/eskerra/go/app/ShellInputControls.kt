package com.eskerra.go.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Size of the buttons inside the compose pill. */
internal val ControlSize = 40.dp

/** The way into search: it looks like the field that takes its place on the search page. */
@Composable
internal fun ShellSearchEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(PillSingleLineHeight)
            .semantics { role = Role.Button },
        shape = RoundedCornerShape(PillCorner),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PillInset),
            horizontalArrangement = Arrangement.spacedBy(PillSpacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(ControlSize), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Search, contentDescription = null)
            }
            Text(
                text = SEARCH_PLACEHOLDER,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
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
internal fun ShellClearNoteButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(ControlSize)) {
        Icon(Icons.Filled.Close, contentDescription = "Clear note")
    }
}

@Composable
internal fun ShellUndoClearButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(ControlSize)) {
        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo clear")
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
