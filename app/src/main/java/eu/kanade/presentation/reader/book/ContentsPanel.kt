package eu.kanade.presentation.reader.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt

/**
 * The table of contents, opened at the chapter being read.
 */
@Composable
internal fun ContentsPanel(state: EpubReaderViewModel.State, actions: BookReaderActions) {
    val current = state.chapterPosition.index
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 3).coerceAtLeast(0))
    Text(
        text = stringResource(MR.strings.book_contents),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = PanelInset, vertical = 8.dp),
    )

    // Where the reader left off: before the last jump when there was one, else the page being read
    val resume = state.jumpOrigin ?: state.locator
    val resumePercent = ((resume?.locations?.totalProgression ?: 0.0) * 100).roundToInt()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PanelInset, vertical = 8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable {
                actions.closePanel()
                if (state.jumpOrigin != null) actions.returnFromJump()
            }
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(MR.strings.book_continue_at, resumePercent),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }

    LazyColumn(state = listState, modifier = Modifier.padding(horizontal = 8.dp)) {
        itemsIndexed(state.chapters) { index, chapter ->
            val isCurrent = index == current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .then(
                        if (isCurrent) {
                            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        } else {
                            Modifier
                        },
                    )
                    .clickable { actions.goTo(chapter) }
                    .semantics { selected = isCurrent }
                    .heightIn(min = 52.dp)
                    .padding(start = 12.dp + (chapter.depth.coerceAtMost(3) * 16).dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                if (isCurrent) {
                    Box(modifier = Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
                Text(
                    text = "${(chapter.startProgression * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium.tabular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
