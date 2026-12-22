package mihon.feature.books.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.MoreVert
import mihon.icons.materialsymbols.rounded.Save
import mihon.icons.materialsymbols.rounded.Share
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.model.BookNote
import tachiyomi.domain.annotation.service.BookNotesFormat
import tachiyomi.domain.annotation.service.BookNotesGroup
import tachiyomi.domain.annotation.service.PlacedNote
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupHorizontalInset
import tachiyomi.presentation.core.components.GroupPosition
import tachiyomi.presentation.core.components.groupedItem
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.SegmentedControl
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

private val TYPE_FILTERS = listOf(
    null to MR.strings.all,
    BookAnnotation.Type.HIGHLIGHT to MR.strings.book_highlights,
    BookAnnotation.Type.NOTE to MR.strings.book_notes,
    BookAnnotation.Type.BOOKMARK to MR.strings.book_bookmarks,
)

@Composable
fun BookNotesContent(
    state: BookNotesViewModel.State,
    snackbarHostState: SnackbarHostState,
    navigateUp: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectType: (BookAnnotation.Type?) -> Unit,
    onSelectColor: (Int?) -> Unit,
    onClearFilter: () -> Unit,
    onOpen: (BookNote) -> Unit,
    onDelete: (BookAnnotation) -> Unit,
    onExport: (chapterId: Long?) -> Unit,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    val hasNotes = state.groups.isNotEmpty()

    Scaffold(
        topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
        topBar = { scrollBehavior ->
            SearchToolbar(
                searchQuery = state.filter.query.takeIf { searching },
                onChangeSearchQuery = {
                    searching = it != null
                    onSearch(it.orEmpty())
                },
                titleContent = { AppBarTitle(stringResource(MR.strings.book_notes_title)) },
                placeholderText = stringResource(MR.strings.book_notes_search),
                navigateUp = navigateUp,
                searchEnabled = hasNotes,
                actions = {
                    if (hasNotes) {
                        IconButton(onClick = { onExport(null) }) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Share,
                                contentDescription = stringResource(MR.strings.book_notes_export_all),
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                largeTitle = true,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        when {
            state.loading -> LoadingScreen(Modifier.padding(contentPadding))
            !hasNotes -> EmptyScreen(MR.strings.book_notes_empty, Modifier.padding(contentPadding))
            else -> LazyColumn(contentPadding = contentPadding) {
                item(key = "types") {
                    SegmentedControl(
                        selectedIndex = TYPE_FILTERS.indexOfFirst { it.first == state.filter.type },
                        segmentCount = TYPE_FILTERS.size,
                        onSegmentClick = { onSelectType(TYPE_FILTERS[it].first) },
                    ) { index, _ ->
                        Text(stringResource(TYPE_FILTERS[index].second), maxLines = 1)
                    }
                }
                item(key = "colors") {
                    ColorFilters(state.filter.color, onSelectColor)
                }
                if (state.shown.isEmpty()) {
                    item(key = "no-match") {
                        NoMatch(onClearFilter)
                    }
                }
                state.shown.forEach { group ->
                    bookGroup(group, onOpen, onDelete, onExport)
                }
            }
        }
    }
}

/** The highlight colours as dots; tapping the chosen one again shows every colour. */
@Composable
private fun ColorFilters(selected: Int?, onSelect: (Int?) -> Unit) {
    val names = listOf(
        MR.strings.book_yellow,
        MR.strings.book_green,
        MR.strings.book_blue,
        MR.strings.book_pink,
    )
    Row(
        modifier = Modifier.padding(horizontal = GroupHorizontalInset),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EpubReaderPreferences.HIGHLIGHT_COLORS.zip(names).forEach { (color, name) ->
            val isSelected = color == selected
            val label = stringResource(name)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .selectable(selected = isSelected, role = Role.Checkbox) {
                        onSelect(color.takeUnless { isSelected })
                    }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .border(
                            width = 2.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                            shape = CircleShape,
                        )
                        .padding(5.dp)
                        .background(Color(color), CircleShape),
                )
            }
        }
    }
}

@Composable
private fun NoMatch(onClearFilter: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(MR.strings.book_notes_no_match),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onClearFilter) {
            Text(stringResource(MR.strings.book_notes_clear))
        }
    }
}

private fun LazyListScope.bookGroup(
    group: BookNotesGroup,
    onOpen: (BookNote) -> Unit,
    onDelete: (BookAnnotation) -> Unit,
    onExport: (Long) -> Unit,
) {
    item(key = "book-${group.chapterId}") {
        Row(
            modifier = Modifier.padding(
                start = GroupHorizontalInset * 2,
                end = GroupHorizontalInset,
                top = 16.dp,
                bottom = 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = pluralStringResource(MR.plurals.book_notes_count, group.notes.size, group.notes.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { onExport(group.chapterId) }) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Share,
                    contentDescription = stringResource(MR.strings.book_notes_export_book, group.title),
                )
            }
        }
    }
    itemsIndexed(group.notes, key = { _, placed -> placed.note.annotation.id }) { index, placed ->
        NoteRow(
            placed = placed,
            position = GroupPosition.of(index, group.notes.size),
            onOpen = { onOpen(placed.note) },
            onDelete = { onDelete(placed.note.annotation) },
        )
    }
}

@Composable
private fun NoteRow(placed: PlacedNote, position: GroupPosition, onOpen: () -> Unit, onDelete: () -> Unit) {
    val annotation = placed.note.annotation
    val isBookmark = annotation.type == BookAnnotation.Type.BOOKMARK
    var menuShown by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .groupedItem(position)
            .clickable(onClickLabel = stringResource(MR.strings.book_notes_open), onClick = onOpen)
            .height(IntrinsicSize.Min)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.width(16.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            if (isBookmark) {
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.Bookmark,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(Color(annotation.color), CircleShape),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val quote = placed.place.quote
            Text(
                text = quote ?: placed.place.sectionTitle ?: stringResource(MR.strings.book_bookmark),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (annotation.note.isNotEmpty()) {
                Text(
                    text = annotation.note,
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = listOfNotNull(placed.place.sectionTitle.takeIf { quote != null }, "${placed.percent}%")
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { menuShown = true }) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.MoreVert,
                    contentDescription = stringResource(MR.strings.action_menu_overflow_description),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuShown, onDismissRequest = { menuShown = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(MR.strings.book_notes_open)) },
                    onClick = {
                        menuShown = false
                        onOpen()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(MR.strings.action_delete)) },
                    onClick = {
                        menuShown = false
                        onDelete()
                    },
                )
            }
        }
    }
}

/** The choice of format and destination for an export of one book, or of all of them if [bookTitle] is null. */
@Composable
fun BookNotesExportOptions(
    bookTitle: String?,
    format: BookNotesFormat,
    onSelectFormat: (BookNotesFormat) -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(PaddingValues(top = 20.dp, bottom = 16.dp)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (bookTitle == null) {
                stringResource(MR.strings.book_notes_export_all)
            } else {
                stringResource(MR.strings.book_notes_export_book, bookTitle)
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .semantics { heading() },
        )
        SegmentedControl(
            selectedIndex = format.ordinal,
            segmentCount = BookNotesFormat.entries.size,
            onSegmentClick = { onSelectFormat(BookNotesFormat.entries[it]) },
        ) { index, _ ->
            val label = when (BookNotesFormat.entries[index]) {
                BookNotesFormat.MARKDOWN -> MR.strings.book_notes_export_markdown
                BookNotesFormat.CSV -> MR.strings.book_notes_export_csv
                BookNotesFormat.TEXT -> MR.strings.book_notes_export_text
            }
            Text(stringResource(label), maxLines = 1)
        }
        Button(
            onClick = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Icon(MaterialSymbols.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(MR.strings.book_notes_export_save),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        FilledTonalButton(
            onClick = onShare,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Icon(MaterialSymbols.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(MR.strings.book_notes_export_share),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
