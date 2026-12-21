package eu.kanade.presentation.reader.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel.Panel
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.rounded.BookmarkAdd
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.EditNote
import mihon.icons.materialsymbols.rounded.KeyboardArrowLeft
import mihon.icons.materialsymbols.rounded.KeyboardArrowRight
import mihon.icons.materialsymbols.rounded.MoreVert
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * The top bar: the page colour with a hairline under it, and the title centred between the buttons.
 */
@Composable
internal fun BookTopBar(
    state: EpubReaderViewModel.State,
    actions: BookReaderActions,
    scrolls: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface)
            .blockTouches()
            .windowInsetsPadding(
                WindowInsets.statusBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                ),
            ),
    ) {
        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            contents = listOf<@Composable () -> Unit>(
                {
                    BarButton(MaterialSymbols.AutoMirroredRounded.ArrowBack, MR.strings.action_bar_up_description) {
                        actions.navigateUp()
                    }
                },
                {
                    Text(
                        text = state.manga?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                },
                { Row { TopBarActions(state, actions, scrolls) } },
            ),
        ) { (backMeasurables, titleMeasurables, actionMeasurables), constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val back = backMeasurables.first().measure(loose)
            val buttons = actionMeasurables.first().measure(loose)
            val room = (constraints.maxWidth - back.width - buttons.width).coerceAtLeast(0)
            val title = titleMeasurables.first().measure(Constraints(maxWidth = room))
            layout(constraints.maxWidth, constraints.maxHeight) {
                fun centred(height: Int) = (constraints.maxHeight - height) / 2
                back.placeRelative(0, centred(back.height))
                // Centred on the screen when it fits there, otherwise pushed off the buttons
                val x = ((constraints.maxWidth - title.width) / 2)
                    .coerceAtMost(constraints.maxWidth - buttons.width - title.width)
                    .coerceAtLeast(back.width)
                title.placeRelative(x, centred(title.height))
                buttons.placeRelative(constraints.maxWidth - buttons.width, centred(buttons.height))
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun TopBarActions(state: EpubReaderViewModel.State, actions: BookReaderActions, scrolls: Boolean) {
    BarButton(MaterialSymbols.Rounded.Search, MR.strings.book_search) { actions.openPanel(Panel.SEARCH) }
    val bookmarked = state.bookmark != null
    BarButton(
        icon = if (bookmarked) FilledBookmark else MaterialSymbols.Rounded.BookmarkAdd,
        label = if (bookmarked) MR.strings.book_remove_bookmark else MR.strings.book_add_bookmark,
        onClick = actions::toggleBookmark,
    )
    var expanded by remember { mutableStateOf(false) }
    Box {
        BarButton(MaterialSymbols.Rounded.MoreVert, MR.strings.action_menu_overflow_description) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val handsFree = if (scrolls) MR.strings.book_auto_scroll else MR.strings.book_auto_turn
            DropdownMenuItem(
                text = { Text(stringResource(handsFree)) },
                onClick = {
                    expanded = false
                    actions.startHandsFree()
                },
            )
            state.nextBook?.let { book ->
                DropdownMenuItem(
                    text = { Text(stringResource(MR.strings.book_next)) },
                    onClick = {
                        expanded = false
                        actions.openBook(book.id)
                    },
                )
            }
            state.previousBook?.let { book ->
                DropdownMenuItem(
                    text = { Text(stringResource(MR.strings.book_previous)) },
                    onClick = {
                        expanded = false
                        actions.openBook(book.id)
                    },
                )
            }
        }
    }
}

@Composable
internal fun BarButton(
    icon: ImageVector,
    label: dev.icerock.moko.resources.StringResource,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Icon(imageVector = icon, contentDescription = stringResource(label))
    }
}

/** The floating pill with the ways into the book's contents, highlights, voice and look. */
@Composable
internal fun BookBottomBar(actions: BookReaderActions, modifier: Modifier = Modifier) {
    FloatingSurface(modifier = modifier) {
        Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val button = Modifier.size(width = 64.dp, height = 48.dp)
            BarButton(MaterialSymbols.AutoMirroredRounded.FormatListBulleted, MR.strings.book_contents, button) {
                actions.openPanel(Panel.CONTENTS)
            }
            BarButton(MaterialSymbols.Rounded.EditNote, MR.strings.book_highlights, button) {
                actions.openPanel(Panel.HIGHLIGHTS)
            }
            BarButton(Headphones, MR.strings.book_read_aloud, button, onClick = actions::startReadAloud)
            val appearance = stringResource(MR.strings.book_appearance)
            Box(
                modifier = button
                    .clip(CircleShape)
                    .clickable { actions.openPanel(Panel.APPEARANCE) }
                    .semantics { contentDescription = appearance },
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "Aa", style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif)
            }
        }
    }
}

/** Steps between the search matches while reading around the one gone to. */
@Composable
internal fun SearchStepper(
    search: EpubReaderViewModel.SearchState,
    index: Int,
    actions: BookReaderActions,
    modifier: Modifier = Modifier,
) {
    FloatingSurface(modifier = modifier) {
        Row(modifier = Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            BarButton(
                icon = MaterialSymbols.Rounded.KeyboardArrowLeft,
                label = MR.strings.book_previous_match,
                enabled = index > 0,
            ) { actions.openSearchResult(index - 1) }
            Text(
                text = stringResource(MR.strings.book_match_of, index + 1, search.results.size),
                style = MaterialTheme.typography.labelLarge.tabular,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { actions.openPanel(Panel.SEARCH) }
                    .widthIn(min = 72.dp)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            BarButton(
                icon = MaterialSymbols.Rounded.KeyboardArrowRight,
                label = MR.strings.book_next_match,
                enabled = index < search.results.lastIndex,
            ) { actions.openSearchResult(index + 1) }
            BarButton(MaterialSymbols.Rounded.Close, MR.strings.action_close, onClick = actions::endSearch)
        }
    }
}

/** Offered at the last page of a book that another follows. */
@Composable
internal fun NextBookPill(title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FloatingSurface(modifier = modifier) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(MR.strings.book_next_named, title),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
            Icon(imageVector = MaterialSymbols.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}
