package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.repository.BookCatalogRepository
import mihon.domain.book.service.mergeEditions
import mihon.domain.book.service.withDetails

@Inject
class GetBookDetails(
    private val repository: BookCatalogRepository,
) {

    /** [book] with the details its list left out. */
    suspend fun await(catalog: BookCatalog, book: Book): Book {
        val detailUrl = book.detailUrl ?: return book
        val feed = repository.getFeed(catalog, detailUrl)
        val details = mergeEditions(feed.books) ?: return book.copy(restricted = true)
        return withDetails(book, details)
    }
}
