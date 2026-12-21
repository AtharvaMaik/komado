package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.book.repository.BookCatalogRepository

@Inject
class RemoveBookCatalog(
    private val repository: BookCatalogRepository,
) {

    fun await(catalogId: String) {
        repository.removeCatalog(catalogId)
    }
}
