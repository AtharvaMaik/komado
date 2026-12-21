package eu.kanade.presentation.reader.book

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.CornerNumber
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt
import kotlin.time.Duration

/**
 * The one number shown over the page. It's the way into the progress card, so its touch target is larger than it.
 */
@Composable
internal fun CornerProgress(
    state: EpubReaderViewModel.State,
    content: CornerNumber,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backing: Color = Color.Transparent,
) {
    val percent = "${(state.progress * 100).roundToInt()}%"
    val pagesLeft = state.chapterPosition.pagesLeft
    val text = when (content) {
        CornerNumber.PERCENT, CornerNumber.OFF -> percent
        CornerNumber.PAGE -> state.position.toString()
        CornerNumber.PAGES_LEFT -> stringResource(MR.strings.book_left, pagesLeft.toString())
        CornerNumber.TIME_LEFT -> state.pace.timeFor(pagesLeft)
            ?.let { stringResource(MR.strings.book_left, formatDuration(it)) }
            ?: percent
    }
    val description = stringResource(MR.strings.book_progress)
    Box(
        modifier = modifier
            .sizeIn(minWidth = 56.dp, minHeight = 48.dp)
            .clickable(interactionSource = null, indication = null, onClickLabel = description, onClick = onClick)
            .padding(start = 6.dp, end = 14.dp, bottom = 10.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Crossfade(targetState = text, label = "cornerNumber") { shown ->
            Text(
                text = shown,
                style = MaterialTheme.typography.labelSmall.tabular,
                color = color.copy(alpha = if (backing == Color.Transparent) 0.45f else 0.7f),
                textAlign = TextAlign.End,
                modifier = Modifier
                    .background(backing, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * The card the corner number grows into, with where the reader is and a line to move through the book.
 */
@Composable
internal fun ProgressCard(
    state: EpubReaderViewModel.State,
    actions: BookReaderActions,
    modifier: Modifier = Modifier,
) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val progress = dragged ?: state.progress
    val targetChapter = dragged
        ?.let { target -> state.chapters.lastOrNull { it.startProgression <= target } }
        ?: state.chapters.getOrNull(state.chapterPosition.index)
    val ticks = remember(state.chapters) {
        // The parts of a book with many sections would crowd the line
        val marked = if (state.chapters.size > 40) state.chapters.filter { it.depth == 0 } else state.chapters
        marked.map { it.startProgression }.filter { it > 0f }.distinct()
    }

    FloatingSurface(
        modifier = modifier.widthIn(max = 320.dp).fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(
                text = targetChapter?.title ?: state.manga?.title.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(modifier = Modifier.padding(top = 12.dp)) {
                Figure(
                    value = stringResource(MR.strings.book_page_of, state.position, state.positionCount),
                    label = stringResource(MR.strings.book_page),
                )
                Figure(
                    value = state.chapterPosition.pagesLeft.toString(),
                    label = stringResource(MR.strings.book_pages_left_chapter),
                )
            }
            val chapterTime = state.pace.timeFor(state.chapterPosition.pagesLeft)
            val bookTime = state.pace.timeFor((state.positionCount - state.position).coerceAtLeast(0))
            Row(modifier = Modifier.padding(top = 12.dp)) {
                Figure(
                    value = chapterTime?.let { formatDuration(it) } ?: "–",
                    label = stringResource(MR.strings.book_time_left_chapter),
                )
                Figure(
                    value = bookTime?.let { formatDuration(it) } ?: "–",
                    label = stringResource(MR.strings.book_time_left_book),
                )
            }
            if (chapterTime == null) {
                Text(
                    text = stringResource(MR.strings.book_learning_pace),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ThinSlider(
                    fraction = progress,
                    onChange = { dragged = it },
                    onFinish = {
                        dragged = null
                        actions.seek(it)
                    },
                    description = stringResource(MR.strings.book_progress),
                    ticks = ticks,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${(progress * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge.tabular,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(min = 44.dp),
                )
            }
            state.jumpOrigin?.locations?.position?.let { origin ->
                TextButton(onClick = actions::returnFromJump, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(MR.strings.book_back_to_page, origin))
                }
            }
        }
    }
}

@Composable
private fun RowScope.Figure(value: String, label: String) {
    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
        Text(text = value, style = MaterialTheme.typography.titleMedium.tabular, maxLines = 1)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun formatDuration(duration: Duration): String {
    val minutes = duration.inWholeMinutes.toInt()
    return when {
        minutes < 1 -> stringResource(MR.strings.book_under_a_minute)
        minutes < 60 -> stringResource(MR.strings.book_minutes, minutes)
        else -> stringResource(MR.strings.book_hours_minutes, minutes / 60, minutes % 60)
    }
}
