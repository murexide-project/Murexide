package com.juhao.murexide.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.input.TextFieldValue

@Composable
fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit
): TextFieldState {
    val state = rememberTextFieldState(initialText = value)
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != currentValue) currentOnValueChange(text)
        }
    }
    return state
}

@Composable
fun rememberSyncedTextFieldState(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit
): TextFieldState {
    val state = rememberTextFieldState(
        initialText = value.text,
        initialSelection = value.selection
    )
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (state.text.toString() != value.text || state.selection != value.selection) {
            state.edit {
                replace(0, length, value.text)
                selection = value.selection
            }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow {
            TextFieldValue(
                text = state.text.toString(),
                selection = state.selection,
                composition = state.composition
            )
        }.collect { newValue ->
            if (
                newValue.text != currentValue.text ||
                newValue.selection != currentValue.selection ||
                newValue.composition != currentValue.composition
            ) {
                currentOnValueChange(newValue)
            }
        }
    }
    return state
}
