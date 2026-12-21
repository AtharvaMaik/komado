package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import mihon.domain.book.repository.BookCatalogRepository
import mihon.domain.book.service.LibraryBooks
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.source.local.LocalSource

@Inject
class GetDownloadedBooks(
    private val repository: BookCatalogRepository,
    private val getFavorites: GetFavorites,
) {

    fun subscribe(): Flow<LibraryBooks> {
        return combine(
            repository.getDownloadedBooks(),
            getFavorites.subscribe(LocalSource.ID),
        ) { downloaded, favorites ->
            LibraryBooks(downloaded, favorites)
        }
    }
}
