package mihon.feature.books.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import kotlinx.coroutines.flow.drop
import mihon.core.navigation.LocalNavigator
import mihon.feature.books.components.messageRes
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Error
import mihon.icons.materialsymbols.roundedfilled.CheckCircle
import mihon.icons.materialsymbols.roundedfilled.Visibility
import mihon.icons.materialsymbols.roundedfilled.VisibilityOff
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupPosition
import tachiyomi.presentation.core.components.groupedItem
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun BookCatalogEditScreen(catalogId: String?) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<BookCatalogEditViewModel, BookCatalogEditViewModel.Factory> {
        create(catalogId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    BookCatalogEditContent(
        state = state,
        navigateUp = navigator::pop,
        onAddressChange = viewModel::setAddress,
        onNameChange = viewModel::setName,
        onUsernameChange = viewModel::setUsername,
        onPasswordChange = viewModel::setPassword,
        onCheck = { viewModel.check() },
        onAllowHttp = { viewModel.check(allowHttpLogin = true) },
        onDismissHttp = viewModel::dismissHttpWarning,
        onSave = { if (viewModel.save()) navigator.pop() },
    )
}

@Composable
fun BookCatalogEditContent(
    state: BookCatalogEditViewModel.State,
    navigateUp: () -> Unit,
    onAddressChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onCheck: () -> Unit,
    onAllowHttp: () -> Unit,
    onDismissHttp: () -> Unit,
    onSave: () -> Unit,
) {
    val check = state.check
    val title = if (state.isNew) MR.strings.book_catalog_add else MR.strings.book_catalog_edit

    Scaffold(
        topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(title),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
                largeTitle = true,
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
        ) {
            CatalogField(
                value = state.address,
                onValueChange = onAddressChange,
                label = stringResource(MR.strings.book_catalog_address),
                position = GroupPosition.First,
                keyboardType = KeyboardType.Uri,
                placeholder = "books.example.org/opds",
            )
            CatalogField(
                value = state.name,
                onValueChange = onNameChange,
                label = stringResource(MR.strings.book_catalog_name),
                position = GroupPosition.Last,
                capitalization = KeyboardCapitalization.Words,
            )

            Text(
                text = stringResource(MR.strings.book_catalog_login),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp),
            )
            CatalogField(
                value = state.username,
                onValueChange = onUsernameChange,
                label = stringResource(MR.strings.book_catalog_username),
                position = GroupPosition.First,
                keyboardType = KeyboardType.Email,
            )
            PasswordField(
                value = state.password,
                onValueChange = onPasswordChange,
                position = GroupPosition.Last,
                onDone = onCheck,
            )

            CheckStatus(check)

            val isChecked = check is BookCatalogEditViewModel.Check.Success
            Button(
                onClick = if (isChecked) onSave else onCheck,
                enabled = state.address.isNotBlank() && check != BookCatalogEditViewModel.Check.Checking,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                val label = when {
                    !isChecked -> MR.strings.book_catalog_check
                    state.isNew -> MR.strings.book_catalog_add_confirm
                    else -> MR.strings.book_catalog_save
                }
                Text(text = stringResource(label), style = MaterialTheme.typography.titleSmall)
            }
        }
    }

    if (check == BookCatalogEditViewModel.Check.ConfirmHttp) {
        AlertDialog(
            onDismissRequest = onDismissHttp,
            title = { Text(text = stringResource(MR.strings.book_catalog_http_title)) },
            text = { Text(text = stringResource(MR.strings.book_catalog_http_message)) },
            confirmButton = {
                TextButton(onClick = onAllowHttp) {
                    Text(text = stringResource(MR.strings.book_catalog_http_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissHttp) { Text(text = stringResource(MR.strings.action_cancel)) }
            },
        )
    }
}

/** A text field drawn as a row of a group. [value] is only where it starts. */
@Composable
private fun CatalogField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    position: GroupPosition,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    placeholder: String? = null,
) {
    val fieldState = rememberFieldState(value, onValueChange)
    TextField(
        state = fieldState,
        label = { Text(text = label) },
        placeholder = placeholder?.let { { Text(text = it) } },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = capitalization,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next,
        ),
        colors = catalogFieldColors(),
        modifier = Modifier
            .groupedItem(position)
            .fillMaxWidth(),
    )
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    position: GroupPosition,
    onDone: () -> Unit,
) {
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val fieldState = rememberFieldState(value, onValueChange)
    SecureTextField(
        state = fieldState,
        label = { Text(text = stringResource(MR.strings.book_catalog_password)) },
        textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        onKeyboardAction = { onDone() },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        trailingIcon = {
            IconButton(onClick = { showPassword = !showPassword }) {
                Icon(
                    imageVector = if (showPassword) {
                        MaterialSymbols.RoundedFilled.VisibilityOff
                    } else {
                        MaterialSymbols.RoundedFilled.Visibility
                    },
                    contentDescription = stringResource(
                        if (showPassword) {
                            MR.strings.book_catalog_hide_password
                        } else {
                            MR.strings.book_catalog_show_password
                        },
                    ),
                )
            }
        },
        colors = catalogFieldColors(),
        modifier = Modifier
            .groupedItem(position)
            .fillMaxWidth(),
    )
}

/** Holds a field's text, taking [value] again when it's filled in from outside while the field is empty. */
@Composable
private fun rememberFieldState(value: String, onValueChange: (String) -> Unit): TextFieldState {
    val fieldState = rememberTextFieldState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (fieldState.text.isEmpty() && value.isNotEmpty()) fieldState.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }
            .drop(1)
            .collect { currentOnValueChange(it) }
    }
    return fieldState
}

// The card behind shows through, so the field reads as a row of the group
@Composable
private fun catalogFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)

@Composable
private fun CheckStatus(check: BookCatalogEditViewModel.Check) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(horizontal = 32.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        when (check) {
            BookCatalogEditViewModel.Check.Idle, BookCatalogEditViewModel.Check.ConfirmHttp -> {}
            BookCatalogEditViewModel.Check.Checking -> StatusLine(
                text = stringResource(MR.strings.book_catalog_checking),
                icon = { CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp) },
            )
            BookCatalogEditViewModel.Check.InvalidAddress -> ErrorLine(
                stringResource(MR.strings.book_catalog_invalid_address),
            )
            is BookCatalogEditViewModel.Check.Failed -> ErrorLine(stringResource(check.error.messageRes))
            is BookCatalogEditViewModel.Check.Success -> StatusLine(
                text = stringResource(MR.strings.book_catalog_found, check.title),
                detail = stringResource(
                    if (check.catalog.searchTemplate != null) {
                        MR.strings.book_catalog_searchable
                    } else {
                        MR.strings.book_catalog_not_searchable
                    },
                ),
                icon = {
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
            )
        }
    }
}

@Composable
private fun ErrorLine(message: String) {
    StatusLine(
        text = message,
        icon = {
            Icon(
                imageVector = MaterialSymbols.Rounded.Error,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
    )
}

@Composable
private fun StatusLine(text: String, icon: @Composable () -> Unit, detail: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() }
        Column {
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
