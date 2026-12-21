package mihon.domain.book.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.repository.BookCatalogRepository

@Inject
class CheckBookCatalog(
    private val repository: BookCatalogRepository,
) {

    /** Loads [catalog]'s front page, returning the catalog's own name and how to search it. */
    suspend fun await(catalog: BookCatalog, password: String?): Result {
        val feed = repository.getFeed(catalog, catalog.url, password, fresh = true)
        val template = feed.searchTemplate ?: feed.searchDescriptionUrl?.let { descriptionUrl ->
            // A catalog that can't be searched is still worth adding
            try {
                repository.getSearchTemplate(catalog, descriptionUrl, password)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        return Result(feed.title, template)
    }

    data class Result(val title: String, val searchTemplate: String?)
}
