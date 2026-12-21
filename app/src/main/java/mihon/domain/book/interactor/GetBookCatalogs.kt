package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.repository.BookCatalogRepository

@Inject
class GetBookCatalogs(
    private val repository: BookCatalogRepository,
) {

    fun subscribe(): Flow<List<BookCatalog>> = repository.getCatalogs()

    fun await(id: String): BookCatalog? = repository.getCatalog(id)

    fun password(id: String): String? = repository.getPassword(id)
}
