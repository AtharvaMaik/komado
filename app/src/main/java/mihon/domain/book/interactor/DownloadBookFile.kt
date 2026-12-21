package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.repository.BookCatalogRepository
import java.io.File

@Inject
class DownloadBookFile(
    private val repository: BookCatalogRepository,
) {

    suspend fun await(catalog: BookCatalog, url: String, target: File, onProgress: (Long, Long?) -> Unit) {
        repository.download(catalog, url, target, onProgress)
    }
}
