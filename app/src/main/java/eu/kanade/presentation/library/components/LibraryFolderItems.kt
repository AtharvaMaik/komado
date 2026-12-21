package eu.kanade.presentation.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.library.LibraryFolder
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Folder
import tachiyomi.domain.category.model.Category
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.components.BadgeGroup
import tachiyomi.presentation.core.i18n.stringResource

internal fun LazyGridScope.libraryFolderGridItems(
    folders: List<LibraryFolder>,
    coverShape: Shape,
    onClickFolder: (Category) -> Unit,
) {
    items(
        count = folders.size,
        key = { index -> "folder-${folders[index].category.id}" },
        contentType = { "library_folder_grid_item" },
    ) { index ->
        val folder = folders[index]
        LibraryFolderGridItem(folder = folder, coverShape = coverShape, onClick = { onClickFolder(folder.category) })
    }
}

internal fun LazyListScope.libraryFolderListItems(
    folders: List<LibraryFolder>,
    onClickFolder: (Category) -> Unit,
) {
    items(
        count = folders.size,
        key = { index -> "folder-${folders[index].category.id}" },
        contentType = { "library_folder_list_item" },
    ) { index ->
        val folder = folders[index]
        LibraryFolderListItem(folder = folder, onClick = { onClickFolder(folder.category) })
    }
}

@Composable
private fun LibraryFolderGridItem(
    folder: LibraryFolder,
    coverShape: Shape,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(MangaCover.Book.ratio)
                .clip(coverShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            FolderCoverMosaic(folder)
            BadgeGroup(
                modifier = Modifier
                    .padding(4.dp)
                    .align(Alignment.TopStart),
            ) {
                Badge(
                    imageVector = MaterialSymbols.Rounded.Folder,
                    color = MaterialTheme.colorScheme.primary,
                    iconColor = MaterialTheme.colorScheme.onPrimary,
                )
                Badge(text = "${folder.itemCount}")
            }
        }
        Text(
            modifier = Modifier.padding(4.dp),
            text = folder.category.name,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun FolderCoverMosaic(folder: LibraryFolder) {
    if (folder.covers.isEmpty()) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
        )
        return
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(MosaicSpacing),
    ) {
        folder.covers.chunked(2).let { rows -> rows + List(2 - rows.size) { emptyList() } }.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(MosaicSpacing),
            ) {
                row.forEach { cover ->
                    MangaCover.Book(
                        data = cover,
                        shape = MaterialTheme.shapes.extraSmall,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun LibraryFolderListItem(
    folder: LibraryFolder,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(56.dp)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = folder.category.name,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
        )
        BadgeGroup {
            Badge(text = "${folder.itemCount}")
        }
    }
}

/** Breadcrumbs from the top level to [path]'s last folder, each opening its folder. */
@Composable
internal fun LibraryFolderPathBar(
    path: List<Category>,
    onClickFolder: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState(), reverseScrolling = true)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onClickFolder(null) }) {
            Text(text = stringResource(MR.strings.label_library))
        }
        path.forEachIndexed { index, folder ->
            Text(text = "›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (index == path.lastIndex) {
                Text(
                    text = folder.name,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelLarge,
                )
            } else {
                TextButton(onClick = { onClickFolder(folder.id) }) {
                    Text(text = folder.name, maxLines = 1)
                }
            }
        }
    }
}

private val MosaicSpacing = 2.dp
