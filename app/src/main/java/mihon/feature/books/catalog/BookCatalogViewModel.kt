package mihon.feature.books.catalog

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.navigation.BookCatalogRoute
import mihon.domain.book.interactor.GetBookCatalogs
import mihon.domain.book.interactor.GetBookFeed
import mihon.domain.book.interactor.GetDownloadedBooks
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.model.BookFacet
import mihon.domain.book.model.BookSection
import mihon.domain.book.service.LibraryBooks
import mihon.domain.book.service.bookAuthorization
import mihon.domain.book.service.expandSearchTemplate
import tachiyomi.core.common.util.system.logcat

@AssistedInject
class BookCatalogViewModel(
    @Assisted private val route: BookCatalogRoute,
    getBookCatalogs: GetBookCatalogs,
    private val getBookFeed: GetBookFeed,
    getDownloadedBooks: GetDownloadedBooks,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(route: BookCatalogRoute): BookCatalogViewModel
    }

    // A catalog can be removed while its pages are still in the back stack
    private val catalog: BookCatalog? = getBookCatalogs.await(route.catalogId)
    private val password = catalog?.let { getBookCatalogs.password(it.id) }

    val state: StateFlow<State>
        field = MutableStateFlow(
            State(
                catalogId = route.catalogId,
                title = route.title ?: catalog?.name.orEmpty(),
                searchable = catalog?.searchTemplate != null,
                query = route.query,
            ),
        )

    private var loading: Job? = null

    /** The pages of the list on screen, as a catalog that links them in a circle would otherwise never end. */
    private val loadedUrls = mutableSetOf<String>()

    /** The page shown when not searching. */
    private var browseUrl = route.url ?: catalog?.url.orEmpty()

    /** The page on screen. */
    private var pageUrl = route.query?.let(::searchUrl) ?: browseUrl

    init {
        getDownloadedBooks.subscribe()
            .onEach { libraryBooks -> state.update { it.copy(libraryBooks = libraryBooks) } }
            .launchIn(viewModelScope)
        load()
    }

    fun coverAuthorization(url: String?): String? {
        if (catalog == null || url == null) return null
        return bookAuthorization(catalog, password, url)
    }

    fun setQuery(query: String?) {
        if (query == null) {
            val wasSearching = pageUrl != browseUrl
            state.update { it.copy(query = null) }
            if (wasSearching) open(browseUrl)
        } else {
            state.update { it.copy(query = query) }
        }
    }

    fun search(query: String) {
        if (query.isBlank()) return
        val url = searchUrl(query) ?: return
        state.update { it.copy(query = query) }
        open(url)
    }

    fun selectFacet(facet: BookFacet) {
        browseUrl = facet.url
        open(facet.url)
    }

    fun refresh() = load(fresh = true)

    fun retry() = load()

    fun loadMore() {
        val current = state.value
        val nextUrl = current.nextUrl ?: return
        if (catalog == null || loading?.isActive == true || current.moreError != null) return
        state.update { it.copy(loadingMore = true) }
        loading = viewModelScope.launch {
            try {
                val feed = getBookFeed.await(catalog, nextUrl)
                loadedUrls += nextUrl
                state.update { previous ->
                    previous.copy(
                        sections = (previous.sections + feed.sections).distinctBy { it.url },
                        books = (previous.books + feed.books).distinctBy { it.key },
                        nextUrl = feed.nextUrl.takeUnless { it in loadedUrls },
                        loadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BookCatalogException) {
                logcat(LogPriority.ERROR, e)
                state.update { it.copy(loadingMore = false, moreError = e.error) }
            }
        }
    }

    fun retryMore() {
        state.update { it.copy(moreError = null) }
        loadMore()
    }

    private fun searchUrl(query: String): String? {
        return catalog?.searchTemplate?.let { expandSearchTemplate(it, query) }
    }

    private fun open(url: String) {
        pageUrl = url
        state.update {
            it.copy(sections = emptyList(), books = emptyList(), facets = emptyList(), nextUrl = null)
        }
        load()
    }

    private fun load(fresh: Boolean = false) {
        if (catalog == null) {
            state.update { it.copy(loading = false, error = BookCatalogError.NotFound) }
            return
        }
        loading?.cancel()
        state.update {
            it.copy(loading = !fresh, refreshing = fresh, loadingMore = false, error = null, moreError = null)
        }
        loading = viewModelScope.launch {
            try {
                val feed = getBookFeed.await(catalog, pageUrl, fresh)
                loadedUrls.clear()
                loadedUrls += pageUrl
                state.update {
                    it.copy(
                        sections = feed.sections.distinctBy { section -> section.url },
                        books = feed.books.distinctBy { book -> book.key },
                        facets = feed.facets,
                        nextUrl = feed.nextUrl,
                        loading = false,
                        refreshing = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BookCatalogException) {
                logcat(LogPriority.ERROR, e)
                state.update { it.copy(loading = false, refreshing = false, error = e.error) }
            }
        }
    }

    @Immutable
    data class State(
        val catalogId: String = "",
        val title: String = "",
        val searchable: Boolean = false,
        /** The search field's text, or null when it's closed. */
        val query: String? = null,
        val loading: Boolean = true,
        val refreshing: Boolean = false,
        val error: BookCatalogError? = null,
        val facets: List<BookFacet> = emptyList(),
        val sections: List<BookSection> = emptyList(),
        val books: List<Book> = emptyList(),
        val nextUrl: String? = null,
        val loadingMore: Boolean = false,
        val moreError: BookCatalogError? = null,
        val libraryBooks: LibraryBooks = LibraryBooks.Empty,
    )
}
