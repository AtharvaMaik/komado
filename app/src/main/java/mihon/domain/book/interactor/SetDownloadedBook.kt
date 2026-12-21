package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.book.repository.BookCatalogRepository

@Inject
class SetDownloadedBook(
    private val repository: BookCatalogRepository,
) {

    fun await(bookKey: String, mangaId: Long) {
        repository.setDownloadedBook(bookKey, mangaId)
    }
}
