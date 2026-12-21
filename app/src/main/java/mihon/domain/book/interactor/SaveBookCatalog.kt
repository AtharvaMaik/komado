package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.repository.BookCatalogRepository

@Inject
class SaveBookCatalog(
    private val repository: BookCatalogRepository,
) {

    /** Adds [catalog], or replaces the one with its id. */
    fun await(catalog: BookCatalog, password: String?) {
        repository.saveCatalog(catalog, password?.takeIf { catalog.username != null })
    }
}
