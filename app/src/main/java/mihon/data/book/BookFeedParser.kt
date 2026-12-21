package mihon.data.book

import kotlinx.serialization.json.Json
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.model.BookFeed

/**
 * Reads an OPDS 1 (Atom) or OPDS 2 (JSON) page fetched from [url].
 *
 * @throws BookCatalogException when it's neither.
 */
fun parseBookFeed(content: ByteArray, url: String): BookFeed {
    val start = content.decodeToString(endIndex = minOf(content.size, 64))
        .removePrefix("\uFEFF")
        .trimStart()
    val feed = try {
        if (start.startsWith("{")) {
            parseOpds2Feed(Json.parseToJsonElement(content.decodeToString()), url)
        } else {
            parseAtomFeed(content, url)
        }
    } catch (e: IllegalArgumentException) {
        // kotlinx.serialization reports malformed JSON and unexpected shapes this way
        throw BookCatalogException(BookCatalogError.NotACatalog, e)
    }
    return feed ?: throw BookCatalogException(BookCatalogError.NotACatalog)
}
