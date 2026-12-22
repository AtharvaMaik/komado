package mihon.feature.books.fonts

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Delete
import tachiyomi.domain.font.model.CustomFont
import tachiyomi.domain.font.model.CustomFontAddResult
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupHorizontalInset
import tachiyomi.presentation.core.components.GroupPosition
import tachiyomi.presentation.core.components.groupedItem
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

/** File pickers name font files in many ways, some only as bytes, so the contents are checked after picking. */
private val FONT_TYPES = arrayOf(
    "font/*",
    "application/x-font-ttf",
    "application/x-font-otf",
    "application/font-sfnt",
    "application/vnd.ms-opentype",
    "application/octet-stream",
)

@Composable
fun BookFontsScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<BookFontsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.add(uris)
    }

    BookFontsContent(
        state = state,
        navigateUp = navigator::pop,
        onAdd = { picker.launch(FONT_TYPES) },
        onRemove = viewModel::remove,
        onDismissRejected = viewModel::dismissRejected,
    )
}

@Composable
fun BookFontsContent(
    state: BookFontsViewModel.State,
    navigateUp: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (CustomFont) -> Unit,
    onDismissRejected: () -> Unit,
) {
    var removing by remember { mutableStateOf<CustomFont?>(null) }

    Scaffold(
        topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.book_fonts_title),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
                largeTitle = true,
            )
        },
    ) { contentPadding ->
        val fonts = state.fonts
        if (fonts == null) {
            LoadingScreen(Modifier.padding(contentPadding))
            return@Scaffold
        }
        LazyColumn(contentPadding = contentPadding) {
            if (state.rejected.isNotEmpty()) {
                item(key = "rejected") {
                    RejectedCard(state.rejected, onDismissRejected)
                }
            }
            if (fonts.isEmpty()) {
                item(key = "empty") {
                    Note(stringResource(MR.strings.book_fonts_empty))
                }
            }
            itemsIndexed(fonts, key = { _, font -> font.id }) { index, font ->
                FontRow(
                    font = font,
                    position = GroupPosition.of(index, fonts.size + 1),
                    onRemove = { removing = font },
                )
            }
            item(key = "add") {
                Row(
                    modifier = Modifier
                        .groupedItem(if (fonts.isEmpty()) GroupPosition.Single else GroupPosition.Last)
                        .fillMaxWidth()
                        .clickable(onClick = onAdd)
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(MR.strings.book_fonts_add),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            item(key = "footer") {
                Note(stringResource(MR.strings.book_fonts_footer))
            }
        }
    }

    removing?.let { font ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(MR.strings.book_fonts_remove_title, font.name)) },
            text = { Text(stringResource(MR.strings.book_fonts_remove_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        removing = null
                        onRemove(font)
                    },
                ) {
                    Text(stringResource(MR.strings.action_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) {
                    Text(stringResource(MR.strings.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = GroupHorizontalInset * 2, vertical = 12.dp),
    )
}

@Composable
private fun RejectedCard(rejected: List<BookFontsViewModel.Rejected>, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .padding(bottom = 16.dp)
            .groupedItem(GroupPosition.Single)
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(MR.strings.book_fonts_rejected),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.error,
        )
        rejected.forEach { file ->
            Column {
                Text(text = file.fileName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = reasonText(file.reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(MR.strings.action_ok))
        }
    }
}

@Composable
private fun reasonText(reason: CustomFontAddResult): String {
    return when (reason) {
        is CustomFontAddResult.AlreadyAdded ->
            stringResource(MR.strings.book_fonts_already_added, reason.font.name)
        CustomFontAddResult.TooLarge -> stringResource(MR.strings.book_fonts_too_large)
        CustomFontAddResult.NotAFont -> stringResource(MR.strings.book_fonts_not_a_font)
        CustomFontAddResult.Failed, is CustomFontAddResult.Added -> stringResource(MR.strings.book_fonts_failed)
    }
}

@Composable
private fun FontRow(font: CustomFont, position: GroupPosition, onRemove: () -> Unit) {
    val family by produceState<FontFamily?>(initialValue = null, font.id) {
        value = withContext(Dispatchers.IO) {
            runCatching { Typeface.Builder(font.file).build() }.getOrNull()?.let { FontFamily(it) }
        }
    }
    Row(
        modifier = Modifier
            .groupedItem(position)
            .fillMaxWidth()
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = font.name,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = family,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(MR.strings.book_fonts_sample),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = family,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Delete,
                contentDescription = stringResource(MR.strings.book_fonts_remove, font.name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
