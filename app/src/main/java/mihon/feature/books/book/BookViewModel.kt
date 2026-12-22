package mihon.feature.books.book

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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.domain.book.interactor.GetBookCatalogs
import mihon.domain.book.interactor.GetBookDetails
import mihon.domain.book.interactor.GetDownloadedBooks
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.model.BookFile
import mihon.domain.book.service.LibraryBooks
import mihon.domain.book.service.bookAuthorization
import mihon.domain.book.service.chooseBookFile
import mihon.feature.books.download.BookDownload
import mihon.feature.books.download.BookDownloader
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.storage.service.StoragePreferences

@AssistedInject
class BookViewModel(
    @Assisted private val catalogId: String,
    @Assisted bookJson: String,
    getBookCatalogs: GetBookCatalogs,
    private val getBookDetails: GetBookDetails,
    getDownloadedBooks: GetDownloadedBooks,
    private val downloader: BookDownloader,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    storagePreferences: StoragePreferences,
    json: Json,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(catalogId: String, bookJson: String): BookViewModel
    }

    private val catalog: BookCatalog? = getBookCatalogs.await(catalogId)
    private val password = catalog?.let { getBookCatalogs.password(it.id) }

    val storageDirectory = storagePreferences.baseStorageDirectory

    // Form fields stay out of navigation state. Reload them when a search opens a detail page directly.
    private val listed = json.decodeFromString<Book>(bookJson).let { book ->
        if (catalog == BookCatalog.OceanOfPdf && book.detailUrl != null) {
            book.copy(downloads = emptyList(), restricted = false)
        } else {
            book
        }
    }

    val state: StateFlow<State>
        field = MutableStateFlow(
            State(book = listed, searchable = catalog?.searchTemplate != null),
        )

    private val eventChannel = Channel<Event>()
    val events = eventChannel.receiveAsFlow()

    init {
        val key = LibraryBooks.libraryKey(catalogId, state.value.book)
        combine(downloader.downloads, getDownloadedBooks.subscribe()) { downloads, libraryBooks ->
            downloads[key] to libraryBooks
        }
            .onEach { (download, libraryBooks) ->
                state.update {
                    it.copy(download = download, libraryMangaId = libraryBooks.find(catalogId, it.book))
                }
            }
            .launchIn(viewModelScope)
        loadDetails()
    }

    fun coverAuthorization(url: String?): String? {
        if (catalog == null || url == null) return null
        return bookAuthorization(catalog, password, url)
    }

    fun loadDetails() {
        val book = state.value.book
        if (!book.needsDetails) return
        if (catalog == null) {
            state.update { it.copy(detailsError = BookCatalogError.NotFound) }
            return
        }
        state.update { it.copy(loadingDetails = true, detailsError = null) }
        viewModelScope.launch {
            try {
                val detailed = getBookDetails.await(catalog, book)
                state.update { it.copy(book = detailed, loadingDetails = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BookCatalogException) {
                logcat(LogPriority.ERROR, e)
                state.update { it.copy(loadingDetails = false, detailsError = e.error) }
            }
        }
    }

    /** Starts the download, asking for a storage folder first when none is set. */
    fun download() {
        val catalog = catalog ?: return
        viewModelScope.launch {
            if (downloader.hasLibraryFolder()) {
                val file = chooseBookFile(state.value.book.downloads) ?: return@launch
                if (catalog == BookCatalog.OceanOfPdf && file.form.isNotEmpty()) {
                    state.update { it.copy(verification = file) }
                } else {
                    downloader.start(catalog, state.value.book)
                }
            } else {
                eventChannel.send(Event.PickFolder)
            }
        }
    }

    fun finishVerification(url: String?) {
        if (state.value.verification == null) return
        state.update { it.copy(verification = null) }
        if (url == null || catalog != BookCatalog.OceanOfPdf) return
        val selected = state.value.book.copy(downloads = listOf(BookFile(url)))
        downloader.start(catalog, selected)
    }

    fun cancelDownload() {
        downloader.cancel(LibraryBooks.libraryKey(catalogId, state.value.book))
    }

    fun read() {
        val mangaId = state.value.libraryMangaId ?: return
        viewModelScope.launch {
            val chapters = getChaptersByMangaId.await(mangaId).sortedByDescending { it.sourceOrder }
            val chapter = chapters.firstOrNull { !it.read } ?: chapters.firstOrNull()
            val event = if (chapter == null) Event.OpenEntry(mangaId) else Event.Read(mangaId, chapter.id)
            eventChannel.send(event)
        }
    }

    @Immutable
    data class State(
        val book: Book,
        val searchable: Boolean = false,
        val loadingDetails: Boolean = false,
        val verification: BookFile? = null,
        val detailsError: BookCatalogError? = null,
        val download: BookDownload? = null,
        val libraryMangaId: Long? = null,
    ) {
        /** Size of the file that would be downloaded. */
        val fileLength: Long? get() = chooseBookFile(book.downloads)?.length
    }

    sealed interface Event {
        data object PickFolder : Event
        data class Read(val mangaId: Long, val chapterId: Long) : Event

        /** The entry has no chapter to open. */
        data class OpenEntry(val mangaId: Long) : Event
    }
}
