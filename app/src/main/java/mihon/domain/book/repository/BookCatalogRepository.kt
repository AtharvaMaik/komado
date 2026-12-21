package mihon.domain.book.repository

import kotlinx.coroutines.flow.Flow
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookFeed
import java.io.File

interface BookCatalogRepository {

    /** The built in catalogs followed by the added ones. */
    fun getCatalogs(): Flow<List<BookCatalog>>

    fun getCatalog(id: String): BookCatalog?

    fun getPassword(catalogId: String): String?

    fun saveCatalog(catalog: BookCatalog, password: String?)

    fun removeCatalog(catalogId: String)

    /**
     * Reads the page at [url] with the login of [catalog].
     *
     * @throws mihon.domain.book.model.BookCatalogException when the page can't be read.
     */
    suspend fun getFeed(
        catalog: BookCatalog,
        url: String,
        password: String? = getPassword(catalog.id),
        fresh: Boolean = false,
    ): BookFeed

    /** Reads the search template out of the OpenSearch description at [url], or null when it has none. */
    suspend fun getSearchTemplate(catalog: BookCatalog, url: String, password: String?): String?

    /**
     * Downloads [url] into [target]. [onProgress] gets the bytes so far and the total, where the server tells it.
     */
    suspend fun download(catalog: BookCatalog, url: String, target: File, onProgress: (Long, Long?) -> Unit)

    /** The library entry each downloaded book became, by catalog and book key. */
    fun getDownloadedBooks(): Flow<Map<String, Long>>

    fun setDownloadedBook(bookKey: String, mangaId: Long)
}
