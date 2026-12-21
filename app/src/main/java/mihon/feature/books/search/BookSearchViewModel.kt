package mihon.feature.books.search

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.book.interactor.GetBookCatalogs
import mihon.domain.book.interactor.GetBookFeed
import mihon.domain.book.interactor.GetDownloadedBooks
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.service.LibraryBooks
import mihon.domain.book.service.bookAuthorization
import mihon.domain.book.service.expandSearchTemplate
import tachiyomi.core.common.util.system.logcat

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class BookSearchViewModel(
    private val getBookCatalogs: GetBookCatalogs,
    private val getBookFeed: GetBookFeed,
    getDownloadedBooks: GetDownloadedBooks,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private var searching: Job? = null
    private val loads = HashMap<String, Job>()

    init {
        getDownloadedBooks.subscribe()
            .onEach { libraryBooks -> state.update { it.copy(libraryBooks = libraryBooks) } }
            .launchIn(viewModelScope)
    }

    fun coverAuthorization(catalog: BookCatalog, url: String?): String? {
        if (url == null || catalog.username == null) return null
        return bookAuthorization(catalog, getBookCatalogs.password(catalog.id), url)
    }

    fun setQuery(query: String) = state.update { it.copy(query = query) }

    fun search(query: String) {
        if (query.isBlank()) return
        searching?.cancel()
        loads.values.forEach { it.cancel() }
        searching = viewModelScope.launch {
            val (searchable, others) = getBookCatalogs.subscribe().first()
                .partition { it.searchTemplate != null }
            state.update { current ->
                current.copy(
                    query = query,
                    results = searchable.map { CatalogResult(it, query) },
                    unsearchable = others.map { it.name },
                )
            }
            searchable.forEach { startLoading(it, query) }
        }
    }

    fun retry(result: CatalogResult) {
        setResult(result.catalog.id, result.copy(books = null, error = null))
        startLoading(result.catalog, result.term)
    }

    private fun startLoading(catalog: BookCatalog, term: String) {
        loads[catalog.id]?.cancel()
        loads[catalog.id] = viewModelScope.launch { load(catalog, term) }
    }

    private suspend fun load(catalog: BookCatalog, term: String) {
        val template = catalog.searchTemplate ?: return
        val result = try {
            val feed = getBookFeed.await(catalog, expandSearchTemplate(template, term))
            CatalogResult(catalog, term, books = feed.books.distinctBy { it.key })
        } catch (e: CancellationException) {
            throw e
        } catch (e: BookCatalogException) {
            logcat(LogPriority.ERROR, e)
            CatalogResult(catalog, term, error = e.error)
        }
        setResult(catalog.id, result)
    }

    private fun setResult(catalogId: String, result: CatalogResult) {
        state.update { current ->
            current.copy(results = current.results.map { if (it.catalog.id == catalogId) result else it })
        }
    }

    @Immutable
    data class State(
        val query: String = "",
        /** Empty until something is searched for. */
        val results: List<CatalogResult> = emptyList(),
        val unsearchable: List<String> = emptyList(),
        val libraryBooks: LibraryBooks = LibraryBooks.Empty,
    )

    /** What one catalog found for [term]; still loading while [books] and [error] are both null. */
    @Immutable
    data class CatalogResult(
        val catalog: BookCatalog,
        val term: String,
        val books: List<Book>? = null,
        val error: BookCatalogError? = null,
    )
}
