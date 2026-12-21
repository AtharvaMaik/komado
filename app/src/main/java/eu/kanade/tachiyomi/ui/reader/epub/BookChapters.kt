package eu.kanade.tachiyomi.ui.reader.epub

import androidx.compose.runtime.Immutable
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication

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

/**
 * The chapters of [publication], from its table of contents or else its resources. [positions] are the book's, by
 * resource.
 */
fun bookChapters(publication: Publication, positions: List<List<Locator>>): List<BookChapter> {
    val resources = publication.readingOrder.map { it.href.toString() }
    fun chapter(link: Link, title: String, depth: Int): BookChapter? {
        val index = resources.indexOf(link.href.toString().substringBefore('#'))
        val start = positions.getOrNull(index)?.firstOrNull()?.locations ?: return null
        return BookChapter(
            title = title,
            link = link,
            depth = depth,
            startPosition = start.position ?: return null,
            startProgression = start.totalProgression?.toFloat() ?: 0f,
        )
    }

    fun flatten(links: List<Link>, depth: Int): List<BookChapter> = links.flatMap { link ->
        listOfNotNull(chapter(link, link.title.orEmpty(), depth)) + flatten(link.children, depth + 1)
    }

    return flatten(publication.tableOfContents, depth = 0).ifEmpty {
        publication.readingOrder.mapIndexedNotNull { index, link ->
            chapter(link, link.title ?: "${index + 1}", depth = 0)
        }
    }
}
