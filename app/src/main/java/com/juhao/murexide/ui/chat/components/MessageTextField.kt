package com.juhao.murexide.ui.chat.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.sp
import com.juhao.murexide.data.MentionToken
import com.juhao.murexide.utils.MentionUtils

@Composable
internal fun MessageTextField(
    value: TextFieldValue,
    mentions: List<MentionToken>,
    enabled: Boolean,
    textColor: Color,
    hintColor: Color,
    textSizeSp: Float,
    focusRequester: FocusRequester,
    hintText: String = "输入消息...",
    onValueChange: (
        value: TextFieldValue,
        mentions: List<MentionToken>,
        insertedText: String,
        insertPosition: Int
    ) -> Unit,
    onFocused: () -> Unit,
    sendOnEnter: Boolean = false,
    onSendKey: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cursorColor = MaterialTheme.colorScheme.primary
    
    var displayValue by remember { mutableStateOf(value) }
    var committedValue by remember { mutableStateOf(value) }
    var committedMentions by remember { mutableStateOf(mentions) }
    val textFieldState = rememberTextFieldState(
        initialText = displayValue.text,
        initialSelection = displayValue.selection
    )
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnSendKey by rememberUpdatedState(onSendKey)

    LaunchedEffect(value) {
        if (displayValue != value) {
            displayValue = value
        }
        if (value.composition == null &&
            (committedValue != value || committedMentions != mentions)
        ) {
            committedValue = value
            committedMentions = mentions
        }
    }

    LaunchedEffect(displayValue) {
        if (
            textFieldState.text.toString() != displayValue.text ||
            textFieldState.selection != displayValue.selection
        ) {
            textFieldState.edit {
                replace(0, length, displayValue.text)
                selection = displayValue.selection
            }
        }
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow {
            TextFieldValue(
                text = textFieldState.text.toString(),
                selection = textFieldState.selection,
                composition = textFieldState.composition
            )
        }.collect { newValue ->
            if (newValue == displayValue) return@collect
            val composing = newValue.composition != null
            if (composing) {
                displayValue = newValue
                currentOnValueChange(newValue, committedMentions, "", newValue.selection.start)
            } else {
                val textEdit = computeTextEdit(committedValue, newValue)
                val newlineSend = sendOnEnter &&
                    textEdit != null &&
                    textEdit.beforeCount == 0 &&
                    textEdit.afterCount == 1 &&
                    newValue.text.substring(textEdit.start, textEdit.start + 1) == "\n"
                if (newlineSend) {
                    displayValue = committedValue
                    textFieldState.edit {
                        replace(0, length, committedValue.text)
                        selection = committedValue.selection
                    }
                    currentOnSendKey()
                } else {
                    val result = if (textEdit != null) {
                        MentionUtils.processEdit(
                            old = committedValue,
                            new = newValue,
                            mentions = committedMentions,
                            textEdit = textEdit
                        )
                    } else {
                        MentionUtils.processEdit(
                            old = committedValue,
                            new = newValue,
                            mentions = committedMentions
                        )
                    }
                    displayValue = result.value
                    committedValue = result.value
                    committedMentions = result.mentions
                    if (
                        textFieldState.text.toString() != result.value.text ||
                        textFieldState.selection != result.value.selection
                    ) {
                        textFieldState.edit {
                            replace(0, length, result.value.text)
                            selection = result.value.selection
                        }
                    }
                    currentOnValueChange(
                        result.value,
                        result.mentions,
                        result.insertedText,
                        result.insertPos
                    )
                }
            }
        }
    }

    BasicTextField(
        state = textFieldState,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (
                    sendOnEnter &&
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.Enter &&
                    !event.isShiftPressed &&
                    !event.isCtrlPressed &&
                    !event.isMetaPressed &&
                    !event.isAltPressed
                ) {
                    onSendKey()
                    true
                } else {
                    false
                }
            },
        enabled = enabled,
        textStyle = TextStyle(
            color = textColor,
            fontSize = textSizeSp.sp,
            lineHeight = (textSizeSp * 1.45).sp
        ),
        cursorBrush = SolidColor(cursorColor),
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.None,
            keyboardType = KeyboardType.Text,
            capitalization = KeyboardCapitalization.Sentences
        ),
        lineLimits = TextFieldLineLimits.MultiLine(1, 5),
        decorator = TextFieldDecorator { innerTextField ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterStart
            ) {
                if (textFieldState.text.isEmpty()) {
                    Text(
                        text = hintText,
                        color = hintColor,
                        fontSize = textSizeSp.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                innerTextField()
            }
        }
    )
}

private fun computeTextEdit(
    old: TextFieldValue,
    new: TextFieldValue
): MentionUtils.TextEdit? {
    val oldText = old.text
    val newText = new.text
    if (oldText == newText) return null

    val prefixLength = oldText.commonPrefixWith(newText).length
    var suffixLength = 0
    val maxSuffixLength = minOf(
        oldText.length - prefixLength,
        newText.length - prefixLength
    )
    while (
        suffixLength < maxSuffixLength &&
        oldText[oldText.lastIndex - suffixLength] == newText[newText.lastIndex - suffixLength]
    ) {
        suffixLength++
    }

    return MentionUtils.TextEdit(
        start = prefixLength,
        beforeCount = oldText.length - prefixLength - suffixLength,
        afterCount = newText.length - prefixLength - suffixLength
    )
}
