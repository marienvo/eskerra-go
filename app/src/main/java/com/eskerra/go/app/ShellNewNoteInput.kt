package com.eskerra.go.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/** Resting height of the compact single-line pill; its 50% radius drives [PillCorner]. */
private val SingleLineHeight = 56.dp

/** Absolute corner radius: 50% of [SingleLineHeight]. Kept fixed so the shape stays identical
 *  once the input grows into multi-line mode (a taller card with the same rounded corners). */
private val PillCorner = 28.dp

private val ControlSpacing = 8.dp
private val HorizontalInset = 12.dp
private val FieldMaxHeight = 180.dp

/**
 * Bottom pill that is the inbox-note composer at rest and the live vault-search field while
 * [searchMode] is on (owned by the shell so it survives navigation). The caller wires
 * [value]/[onValueChange] to the inbox-note draft or the search query. Search has its own round
 * button left of the pill; inside search the pill shows back and clear instead of save.
 * Without [composeEnabled] only that button shows until search starts.
 *
 * [fieldSignal] carries one-shot focus/caret instructions (a share prefilling the draft, a save
 * releasing the keyboard, the search button asking for the keyboard) and is handed back through
 * [onFieldSignalHandled]. The text remains owned by the caller; only the selection lives here.
 */
@Composable
fun ShellNewNoteInput(
    searchMode: Boolean,
    onSearchModeChange: (Boolean) -> Unit,
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    submitEnabled: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    modifier: Modifier = Modifier,
    composeEnabled: Boolean = true,
    fieldSignal: ShellFieldSignal? = null,
    onFieldSignalHandled: () -> Unit = {}
) {
    // A draft with a line break has its full height at once, instead of growing after a frame.
    var isMultiline by remember { mutableStateOf('\n' in value) }

    var fieldState by remember { mutableStateOf(TextFieldValue(value)) }
    // The caller's text is the single source of truth: when it changes underneath us (save reset,
    // note/search swap, share prefill) the field follows it. While typing the caller echoes the
    // same string back, so this is a no-op and the IME composition survives.
    val fieldValue = syncFieldValue(fieldState, value).also { fieldState = it }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val keyboard = rememberPillKeyboard()

    val showField = composeEnabled || searchMode

    LaunchedEffect(fieldSignal, showField) {
        // The draft's caret waits for the field.
        if (!showField && fieldSignal is ShellFieldSignal.PlaceCaret) return@LaunchedEffect
        when (val signal = fieldSignal) {
            is ShellFieldSignal.PlaceCaret -> {
                fieldState = caretFieldValue(value, signal.offset)
                runCatching { focusRequester.requestFocus() }
                keyboardController?.show()
            }
            is ShellFieldSignal.ReleaseFocus -> {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
            is ShellFieldSignal.FocusAndSelectAll -> {
                fieldState = selectAllFieldValue(value)
                focusRequester.requestFocus()
                keyboardController?.show()
            }
            null -> return@LaunchedEffect
        }
        onFieldSignalHandled()
    }

    // Leaving search hands the field back to the draft: do not keep typing into it unnoticed.
    var wasSearchMode by remember { mutableStateOf(searchMode) }
    LaunchedEffect(searchMode) {
        val leftSearch = wasSearchMode && !searchMode
        wasSearchMode = searchMode
        if (leftSearch && fieldSignal !is ShellFieldSignal.PlaceCaret) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    // A search term never wraps, whatever height the draft had.
    val multiline = isMultiline && !searchMode

    // Horizontal space the action button (and the gap before it) claims from the field in
    // single-line mode. In multi-line mode the field is full width, so this is exactly how much
    // narrower the field becomes when collapsing back — used to keep the mode switch stable.
    val reservedPx = with(LocalDensity.current) { (ControlSize + ControlSpacing).toPx() }
    val onTextLayout: (TextLayoutResult) -> Unit = { result ->
        if (!searchMode) {
            isMultiline = when {
                result.lineCount > 1 -> true
                // Currently single-line and still one line at the narrow width: stay single-line.
                !isMultiline -> false
                // Currently multi-line and now one line at full width: collapse only if the text
                // also fits the narrower single-line row. getLineRight(0) is the intrinsic text
                // width, so this comparison is stable and does not oscillate at the wrap boundary.
                else -> result.getLineRight(0) + reservedPx > result.size.width
            }
        }
    }

    val placeholder = if (searchMode) "Search in vault..." else "New inbox note..."
    val actionButton: @Composable () -> Unit = {
        ShellSaveNoteButton(isSaving = isSaving, enabled = submitEnabled, onClick = onSubmit)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(if (keyboard.isOurs) WindowInsets.ime else NoInsets),
        horizontalArrangement = Arrangement.spacedBy(ControlSpacing),
        verticalAlignment = Alignment.Bottom
    ) {
        if (!searchMode) {
            ShellSearchButton(size = SingleLineHeight, onClick = { onSearchModeChange(true) })
        }
        if (showField) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(PillCorner),
                tonalElevation = 3.dp,
                shadowElevation = 8.dp
            ) {
                // The text field stays at one unconditional call site inside this persistent Row so its
                // composition identity (and keyboard focus) survives both the single-line <->
                // multi-line switch and the note <-> search switch. Only the buttons around it change.
                Column(modifier = Modifier.padding(vertical = if (multiline) 12.dp else 0.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (multiline) {
                                    Modifier
                                } else {
                                    Modifier.heightIn(
                                        min = SingleLineHeight
                                    )
                                }
                            )
                            .padding(horizontal = HorizontalInset),
                        horizontalArrangement = Arrangement.spacedBy(ControlSpacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (searchMode) {
                            ShellSearchCloseButton(onClick = { onSearchModeChange(false) })
                        }
                        NewNoteField(
                            value = fieldValue,
                            onValueChange = { typed ->
                                val next = if (searchMode) singleLineFieldValue(typed) else typed
                                fieldState = next
                                if (next.text != value) {
                                    onValueChange(next.text)
                                }
                            },
                            searchMode = searchMode,
                            readOnly = isSaving,
                            placeholder = placeholder,
                            onTextLayout = onTextLayout,
                            focusRequester = focusRequester,
                            modifier = Modifier
                                .weight(1f)
                                // Not isFocused: the scroll container in between is a focus target too.
                                .onFocusChanged { keyboard.focused = it.hasFocus }
                        )
                        if (searchMode && value.isNotEmpty()) {
                            ShellSearchClearButton(
                                onClick = {
                                    onValueChange("")
                                    focusRequester.requestFocus()
                                    keyboardController?.show()
                                }
                            )
                        }
                        if (!searchMode && !multiline) {
                            actionButton()
                        }
                    }
                    if (multiline) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HorizontalInset, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            actionButton()
                        }
                    }
                    errorMessage?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(
                                start = HorizontalInset + 8.dp,
                                end = HorizontalInset,
                                bottom = 8.dp
                            )
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun NewNoteField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    searchMode: Boolean,
    readOnly: Boolean,
    placeholder: String,
    onTextLayout: (TextLayoutResult) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onSurface
    )
    val placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .heightIn(max = FieldMaxHeight)
            .verticalScroll(scrollState)
            .focusRequester(focusRequester),
        readOnly = readOnly,
        singleLine = searchMode,
        keyboardOptions = if (searchMode) {
            KeyboardOptions(imeAction = ImeAction.Search)
        } else {
            KeyboardOptions.Default
        },
        // Results follow the typing, so the search key only has to get the keyboard out of the way.
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        textStyle = textStyle,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        onTextLayout = onTextLayout,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle,
                        color = placeholderColor
                    )
                }
                innerTextField()
            }
        }
    )
}
