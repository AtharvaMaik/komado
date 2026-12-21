package eu.kanade.tachiyomi.ui.reader.epub

import androidx.compose.runtime.Immutable
import org.readium.r2.shared.publication.Link

/**
 * An entry of the table of contents. [startPosition] is the first of the book's positions in its resource, counted
 * from 1.
 */
@Immutable
data class BookChapter(
    val title: String,
    val link: Link,
    val depth: Int,
    val startPosition: Int,
    val startProgression: Float,
)

/**
 * Where a position falls among the chapters.
 */
data class ChapterPosition(
    val index: Int,
    val pagesLeft: Int,
)

/**
 * Finds [position] among [chapters], of a book with [positionCount] positions. Entries starting on the same position
 * count as one chapter, the first of them.
 */
fun chapterAt(chapters: List<BookChapter>, position: Int, positionCount: Int): ChapterPosition {
    val start = chapters.lastOrNull { it.startPosition <= position }?.startPosition
    val index = chapters.indexOfFirst { it.startPosition == start }
    val nextStart = chapters.filter { it.startPosition > position }.minOfOrNull { it.startPosition }
    val end = nextStart?.minus(1) ?: positionCount
    return ChapterPosition(index, (end - position).coerceAtLeast(0))
}
