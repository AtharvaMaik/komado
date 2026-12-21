package eu.kanade.presentation.reader.book

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Share
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.SegmentedControl
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt

private enum class HighlightFilter(val type: BookAnnotation.Type?) {
    ALL(null),
    BOOKMARKS(BookAnnotation.Type.BOOKMARK),
    HIGHLIGHTS(BookAnnotation.Type.HIGHLIGHT),
    NOTES(BookAnnotation.Type.NOTE),
}

/**
 * The book's bookmarks, highlights and notes, in the order they appear in it.
 */
@Composable
internal fun HighlightsPanel(state: EpubReaderViewModel.State, actions: BookReaderActions) {
    var filter by rememberSaveable { mutableStateOf(HighlightFilter.ALL) }
    val marks = remember(state.annotations) {
        state.annotations
            .mapNotNull { annotation ->
                val locator = Locator.fromJSON(JSONObject(annotation.locator)) ?: return@mapNotNull null
                annotation to locator
            }
            .sortedBy { (_, locator) -> locator.locations.totalProgression ?: 0.0 }
    }
    val shown = marks.filter { (annotation, _) -> filter.type == null || annotation.type == filter.type }

    Row(
        modifier = Modifier.padding(start = PanelInset, end = 8.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(MR.strings.book_highlights),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        if (marks.isNotEmpty()) {
            BarButton(MaterialSymbols.Rounded.Share, MR.strings.book_export, onClick = actions::exportAnnotations)
        }
    }
    SegmentedControl(
        selectedIndex = filter.ordinal,
        segmentCount = HighlightFilter.entries.size,
        onSegmentClick = { filter = HighlightFilter.entries[it] },
    ) { index, _ ->
        val title = when (HighlightFilter.entries[index]) {
            HighlightFilter.ALL -> MR.strings.all
            HighlightFilter.BOOKMARKS -> MR.strings.book_bookmarks
            HighlightFilter.HIGHLIGHTS -> MR.strings.book_highlights
            HighlightFilter.NOTES -> MR.strings.book_notes
        }
        Text(stringResource(title), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    if (shown.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(MR.strings.book_highlights_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn {
        items(shown, key = { (annotation, _) -> annotation.id }) { (annotation, locator) ->
            val dismissState = rememberSwipeToDismissBoxState()
            SwipeToDismissBox(
                state = dismissState,
                onDismiss = { actions.deleteAnnotation(annotation.id) },
                backgroundContent = {
                    val alignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                        Alignment.CenterStart
                    } else {
                        Alignment.CenterEnd
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 24.dp),
                        contentAlignment = alignment,
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                },
            ) {
                MarkRow(annotation, locator, actions)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MarkRow(annotation: BookAnnotation, locator: Locator, actions: BookReaderActions) {
    var menuShown by remember { mutableStateOf(false) }
    val isBookmark = annotation.type == BookAnnotation.Type.BOOKMARK
    Column(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { actions.goToAnnotation(annotation.id) },
                    onLongClick = { menuShown = true },
                )
                .height(IntrinsicSize.Min)
                .padding(horizontal = PanelInset, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.width(16.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                if (isBookmark) {
                    Icon(
                        imageVector = FilledBookmark,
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
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val quote = locator.text.highlight?.takeIf { it.isNotBlank() }
                Text(
                    text = quote ?: locator.title ?: stringResource(MR.strings.book_bookmark),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (annotation.note.isNotEmpty()) {
                    Text(
                        text = annotation.note,
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val percent = ((locator.locations.totalProgression ?: 0.0) * 100).roundToInt()
                Text(
                    text = listOfNotNull(locator.title.takeIf { quote != null }, "$percent%").joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DropdownMenu(expanded = menuShown, onDismissRequest = { menuShown = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(MR.strings.action_delete)) },
                    onClick = {
                        menuShown = false
                        actions.deleteAnnotation(annotation.id)
                    },
                )
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(start = PanelInset + 28.dp),
        )
    }
}
