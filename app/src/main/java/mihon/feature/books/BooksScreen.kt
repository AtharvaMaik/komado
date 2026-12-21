package mihon.feature.books

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mihon.domain.book.model.BookCatalog
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Folder
import mihon.icons.materialsymbols.rounded.LocalLibrary
import mihon.icons.materialsymbols.rounded.MoreVert
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Search
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupPosition
import tachiyomi.presentation.core.components.groupedItem
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun BooksScreen(
    catalogs: List<BookCatalog>,
    contentPadding: PaddingValues,
    onClickSearch: () -> Unit,
    onClickCatalog: (BookCatalog) -> Unit,
    onClickAdd: () -> Unit,
    onClickEdit: (BookCatalog) -> Unit,
    onClickRemove: (BookCatalog) -> Unit,
    onClickImportFiles: () -> Unit,
    onClickImportFolder: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "device_header") {
            SectionHeader(stringResource(MR.strings.book_from_device))
        }
        item(key = "import_files") {
            ActionRow(
                title = stringResource(MR.strings.action_import_epub),
                icon = MaterialSymbols.Rounded.Add,
                position = GroupPosition.First,
                onClick = onClickImportFiles,
            )
        }
        item(key = "import_folder") {
            ActionRow(
                title = stringResource(MR.strings.action_import_epub_folder),
                icon = MaterialSymbols.Rounded.Folder,
                position = GroupPosition.Last,
                onClick = onClickImportFolder,
            )
        }
        item(key = "search") {
            SearchField(onClickSearch)
        }
        item(key = "header") {
            SectionHeader(stringResource(MR.strings.book_catalogs))
        }
        itemsIndexed(catalogs, key = { _, catalog -> catalog.id }) { index, catalog ->
            CatalogRow(
                catalog = catalog,
                position = GroupPosition.of(index, catalogs.size),
                onClick = { onClickCatalog(catalog) },
                onClickEdit = { onClickEdit(catalog) },
                onClickRemove = { onClickRemove(catalog) },
            )
        }
        item(key = "add") {
            ActionRow(
                title = stringResource(MR.strings.book_catalog_add),
                icon = MaterialSymbols.Rounded.Add,
                position = GroupPosition.Single,
                onClick = onClickAdd,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        item(key = "help") {
            Text(
                text = stringResource(MR.strings.book_catalog_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 32.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun ActionRow(
    title: String,
    icon: ImageVector,
    position: GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .groupedItem(position)
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RowIcon(icon)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun SearchField(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(MR.strings.book_search_all),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CatalogRow(
    catalog: BookCatalog,
    position: GroupPosition,
    onClick: () -> Unit,
    onClickEdit: () -> Unit,
    onClickRemove: () -> Unit,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    val host = remember(catalog.url) { catalog.url.toHttpUrlOrNull()?.host ?: catalog.url }
    Row(
        modifier = Modifier
            .groupedItem(position)
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = { isMenuOpen = true }.takeUnless { catalog.builtIn },
            )
            .heightIn(min = 68.dp)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RowIcon(if (catalog.builtIn) MaterialSymbols.Rounded.LocalLibrary else MaterialSymbols.Rounded.Public)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = catalog.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = host,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!catalog.builtIn) {
            Box {
                IconButton(onClick = { isMenuOpen = true }) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.MoreVert,
                        contentDescription = stringResource(MR.strings.book_catalog_more, catalog.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(MR.strings.action_edit)) },
                        onClick = {
                            isMenuOpen = false
                            onClickEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(MR.strings.action_remove)) },
                        onClick = {
                            isMenuOpen = false
                            onClickRemove()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
fun RemoveCatalogDialog(catalog: BookCatalog, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(MR.strings.book_catalog_remove_title, catalog.name)) },
        text = { Text(text = stringResource(MR.strings.book_catalog_remove_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(text = stringResource(MR.strings.action_remove)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(MR.strings.action_cancel)) }
        },
    )
}
