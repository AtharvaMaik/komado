package tachiyomi.source.local

import org.jsoup.nodes.Document

/** What tells one book from another. */
data class BookIdentity(
    val identifier: String?,
    val title: String,
    val author: String?,
    val size: Long,
)

/** Shorter identifiers, such as "1" or "BookId", are left over from templates and shared between books. */
private const val MIN_IDENTIFIER_LENGTH = 8

/** The identity of the book described by [packageDocument], in a file of [size] bytes called [fileName]. */
fun readBookIdentity(packageDocument: Document, fileName: String, size: Long): BookIdentity {
    val identifiers = packageDocument.getElementsByTag("dc:identifier")
    val uniqueId = packageDocument.getElementsByTag("package").first()?.attr("unique-identifier")
    val identifier = (identifiers.firstOrNull { it.id() == uniqueId } ?: identifiers.firstOrNull())
        ?.text()
        ?.trim()
        ?.takeIf { it.length >= MIN_IDENTIFIER_LENGTH }
    return BookIdentity(
        identifier = identifier,
        title = packageDocument.getElementsByTag("dc:title").first()?.text()?.takeIf { it.isNotBlank() } ?: fileName,
        author = packageDocument.getElementsByTag("dc:creator").first()?.text()?.takeIf { it.isNotBlank() },
        size = size,
    )
}

/**
 * Whether both are the same file of a book: the same size, and the same identifier or title and author. A corrected
 * edition keeps its identifier, so that alone isn't enough.
 */
fun isSameBook(first: BookIdentity, second: BookIdentity): Boolean {
    if (first.size != second.size) return false
    if (first.identifier != null && first.identifier == second.identifier) return true
    return first.title.equals(second.title, ignoreCase = true) &&
        first.author.orEmpty().equals(second.author.orEmpty(), ignoreCase = true)
}
