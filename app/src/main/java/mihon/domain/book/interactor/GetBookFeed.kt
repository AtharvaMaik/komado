package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookFeed
import mihon.domain.book.repository.BookCatalogRepository

@Inject
class GetBookFeed(
    private val repository: BookCatalogRepository,
) {

    suspend fun await(catalog: BookCatalog, url: String, fresh: Boolean = false): BookFeed {
        return repository.getFeed(catalog, url, fresh = fresh)
    }
}
