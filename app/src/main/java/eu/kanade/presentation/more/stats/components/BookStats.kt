package eu.kanade.presentation.more.stats.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.toDurationString
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.plus
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.EditNote
import tachiyomi.domain.reading.service.BookReadingStats
import tachiyomi.domain.reading.service.HEATMAP_WEEKS
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SectionCard
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import java.text.NumberFormat
import java.time.Month
import java.time.format.TextStyle
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/** The Books part of the statistics screen. Nothing is added while [stats] is still loading. */
fun LazyListScope.bookStats(stats: BookReadingStats?, onClickNotes: () -> Unit) {
    if (stats == null) return
    if (stats.isEmpty) {
        item {
            SectionCard(MR.strings.book_tab) {
                Text(
                    text = stringResource(MR.strings.book_stats_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else {
        item {
            SectionCard(MR.strings.book_tab) {
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium)) {
                    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                        StatsItem(readTime(stats.todayMillis), stringResource(MR.strings.book_stats_today))
                        StatsItem(readTime(stats.weekMillis), stringResource(MR.strings.book_stats_week))
                        StatsItem(readTime(stats.totalMillis), stringResource(MR.strings.book_stats_total))
                    }
                    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                        StatsItem(stats.booksFinished.toString(), stringResource(MR.strings.book_stats_finished))
                        StatsItem(
                            pluralStringResource(MR.plurals.book_stats_days, stats.streakDays, stats.streakDays),
                            stringResource(MR.strings.book_stats_streak),
                        )
                        StatsItem(
                            stats.pagesPerHour?.let { NumberFormat.getIntegerInstance().format(it) } ?: "—",
                            stringResource(MR.strings.book_stats_pace),
                        )
                    }
                }
            }
        }
        item {
            SectionCard(MR.strings.book_stats_heatmap) {
                Heatmap(stats.heatmapStart, stats.heatmap)
            }
        }
    }
    item {
        SectionCard {
            TextPreferenceWidget(
                title = stringResource(MR.strings.book_notes_title),
                icon = MaterialSymbols.Rounded.EditNote,
                onPreferenceClick = onClickNotes,
            )
        }
    }
}

@Composable
private fun readTime(millis: Long): String {
    val context = LocalContext.current
    val none = stringResource(MR.strings.book_stats_no_time)
    return remember(millis) { millis.milliseconds.toDurationString(context, fallback = none) }
}

/** A square for each day, a column for each week, darker the longer the day's reading. */
@Composable
private fun Heatmap(start: LocalDate, days: List<Long?>) {
    val colorScheme = MaterialTheme.colorScheme
    val colors = remember(colorScheme) {
        listOf(colorScheme.surfaceContainerHighest) +
            listOf(0.3f, 0.52f, 0.76f, 1f).map { colorScheme.primary.copy(alpha = it) }
                .map { it.compositeOver(colorScheme.surfaceContainerHighest) }
    }
    val daysSoFar = days.count { it != null }
    val daysRead = days.count { it != null && it > 0 }
    val description = stringResource(MR.strings.book_stats_heatmap_description, daysRead, daysSoFar)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .widthIn(max = 360.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MonthLabels(start)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(HEATMAP_WEEKS / 7f),
        ) {
            val cell = size.width / HEATMAP_WEEKS
            val gap = 2.dp.toPx()
            days.forEachIndexed { index, millis ->
                if (millis == null) return@forEachIndexed
                val week = index / 7
                val column = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) {
                    HEATMAP_WEEKS - 1 - week
                } else {
                    week
                }
                drawRoundRect(
                    color = colors[heatLevel(millis)],
                    topLeft = Offset(column * cell + gap, (index % 7) * cell + gap),
                    size = Size(cell - gap * 2, cell - gap * 2),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
        }
        Legend(colors)
    }
}

private fun heatLevel(millis: Long): Int {
    val time = millis.milliseconds
    return when {
        millis <= 0 -> 0
        time < 15.minutes -> 1
        time < 30.minutes -> 2
        time < 60.minutes -> 3
        else -> 4
    }
}

/** A month's name over the first week that starts in it. */
@Composable
private fun MonthLabels(start: LocalDate) {
    val locale = LocalLocale.current.platformLocale
    Row(modifier = Modifier.fillMaxWidth()) {
        val months = List(HEATMAP_WEEKS) { start.plus(it, DateTimeUnit.WEEK).month.number }
        months.forEachIndexed { week, month ->
            val isNew = week > 0 && months[week - 1] != month
            // The first column is only named when the next month is far enough away to not run into it
            val isOpening = week == 0 && months[2] == month
            Box(modifier = Modifier.weight(1f)) {
                if (isNew || isOpening) {
                    Text(
                        text = Month.of(month).getDisplayName(TextStyle.SHORT, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                    )
                } else {
                    Text(text = "", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun Legend(colors: List<Color>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(MR.strings.book_stats_less),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        colors.forEach { color ->
            Canvas(modifier = Modifier.size(12.dp)) {
                drawRoundRect(color = color, cornerRadius = CornerRadius(3.dp.toPx()))
            }
        }
        Text(
            text = stringResource(MR.strings.book_stats_more),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.size(2.dp))
    }
}
