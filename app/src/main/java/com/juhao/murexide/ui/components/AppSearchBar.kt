package com.juhao.murexide.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.juhao.murexide.ui.icons.AppIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSearch: (String) -> Unit = {}
) {
    val state = rememberSearchBarState()
    val textFieldState = rememberSyncedTextFieldState(query, onQueryChange)
    SearchBar(
        state = state,
        inputField = {
            SearchBarDefaults.InputField(
                textFieldState = textFieldState,
                searchBarState = state,
                onSearch = onSearch,
                enabled = enabled,
                placeholder = { Text(placeholder) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(AppIcons.Close, contentDescription = "清除")
                        }
                    }
                },
                shape = SearchBarDefaults.inputFieldShape,
                colors = SearchBarDefaults.inputFieldColors(),
                interactionSource = null
            )
        },
        modifier = modifier,
        shape = SearchBarDefaults.inputFieldShape,
        colors = SearchBarDefaults.colors(),
        tonalElevation = SearchBarDefaults.TonalElevation,
        shadowElevation = 0.dp
    )
}
