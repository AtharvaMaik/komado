package mihon.domain.book.service

import mihon.domain.book.model.Book
import mihon.domain.book.model.BookFile

const val EPUB_MEDIA_TYPE = "application/epub+zip"

/** The file to download: EPUB 3 with images where there's a choice, else the first one offered. */
fun chooseBookFile(files: List<BookFile>): BookFile? = files.maxByOrNull(::preference)

private fun preference(file: BookFile): Int {
    val description = "${file.url.substringBefore('?')} ${file.title.orEmpty()}".lowercase()
    var score = 0
    if ("noimages" in description || "no images" in description) score -= 8
    if ("epub3" in description) score += 4
    if ("images" in description) score += 2
    // Standard Ebooks' advanced files use features many readers lack
    if ("advanced" in description) score -= 1
    return score
}

/**
 * Puts the editions of one book, listed as separate entries, together. The first entry's details win, and every
 * edition's files are offered.
 */
fun mergeEditions(editions: List<Book>): Book? {
    val first = editions.firstOrNull() ?: return null
    val downloads = editions.flatMap { it.downloads }.distinctBy { it.url }
    return first.copy(
        summary = editions.firstNotNullOfOrNull { it.summary },
        coverUrl = editions.firstNotNullOfOrNull { it.coverUrl },
        language = editions.firstNotNullOfOrNull { it.language },
        published = editions.firstNotNullOfOrNull { it.published },
        authors = editions.map { it.authors }.firstOrNull { it.isNotEmpty() }.orEmpty(),
        subjects = editions.flatMap { it.subjects }.distinct(),
        related = editions.flatMap { it.related }.distinctBy { it.url },
        downloads = downloads,
        restricted = downloads.isEmpty() && editions.any { it.restricted },
    )
}

/** Fills the details [listed] was missing from the [details] page, keeping what identifies the listed book. */
fun withDetails(listed: Book, details: Book): Book {
    return details.copy(
        id = listed.id,
        title = listed.title,
        authors = details.authors.ifEmpty { listed.authors },
        coverUrl = details.coverUrl ?: listed.coverUrl,
        detailUrl = listed.detailUrl,
    )
}
