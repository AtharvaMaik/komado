package mihon.feature.books.notes

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.util.storage.getUriCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.annotation.interactor.DeleteBookAnnotation
import tachiyomi.domain.annotation.interactor.GetAllBookNotes
import tachiyomi.domain.annotation.interactor.InsertBookAnnotation
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.service.BookNotesFilter
import tachiyomi.domain.annotation.service.BookNotesFormat
import tachiyomi.domain.annotation.service.BookNotesGroup
import tachiyomi.domain.annotation.service.exportBookNotes
import tachiyomi.domain.annotation.service.exportFileName
import tachiyomi.domain.annotation.service.filterBookNotes
import tachiyomi.domain.annotation.service.groupBookNotes
import tachiyomi.i18n.MR
import java.io.File

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class BookNotesViewModel(
    // The application context, which lives as long as the process does
    @SuppressLint("StaticFieldLeak")
    private val context: Context,
    getAllBookNotes: GetAllBookNotes,
    private val insertBookAnnotation: InsertBookAnnotation,
    private val deleteBookAnnotation: DeleteBookAnnotation,
) : ViewModel() {

    private val filter = MutableStateFlow(BookNotesFilter())

    val state = combine(getAllBookNotes.subscribe(), filter) { notes, filter ->
        val groups = groupBookNotes(notes)
        State(groups = groups, shown = filterBookNotes(groups, filter), filter = filter, loading = false)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), State())

    private val eventChannel = Channel<Event>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    fun search(query: String) {
        filter.update { it.copy(query = query) }
    }

    fun selectType(type: BookAnnotation.Type?) {
        filter.update { it.copy(type = type) }
    }

    fun selectColor(color: Int?) {
        filter.update { it.copy(color = color) }
    }

    fun clearFilter() {
        filter.value = BookNotesFilter()
    }

    fun delete(annotation: BookAnnotation) {
        viewModelScope.launch {
            deleteBookAnnotation.await(annotation.id)
            eventChannel.send(Event.Deleted(annotation))
        }
    }

    fun undoDelete(annotation: BookAnnotation) {
        viewModelScope.launch { insertBookAnnotation.await(annotation) }
    }

    /** Writes the notes of the book of [chapterId], or of all books if null, to the document at [uri]. */
    fun save(uri: Uri, chapterId: Long?, format: BookNotesFormat) {
        export {
            val (_, text) = content(chapterId, format)
            val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Couldn't open $uri")
            output.use { it.write(text.toByteArray()) }
            Event.Saved
        }
    }

    fun share(chapterId: Long?, format: BookNotesFormat) {
        export {
            val (name, text) = content(chapterId, format)
            val directory = File(context.cacheDir, SHARE_DIRECTORY)
            directory.deleteRecursively()
            directory.mkdirs()
            val file = File(directory, name).apply { writeText(text) }
            Event.Share(file.getUriCompat(context), format)
        }
    }

    private fun export(write: suspend () -> Event) {
        viewModelScope.launch {
            val event = try {
                withContext(Dispatchers.IO) { write() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
                Event.ExportFailed
            }
            eventChannel.send(event)
        }
    }

    /** The file name and text of an export, which takes all of a book's notes whatever is being filtered. */
    private suspend fun content(chapterId: Long?, format: BookNotesFormat): Pair<String, String> {
        // Picking where to save can outlive the app, which then starts without the notes
        val groups = state.first { !it.loading }.groups.filter { chapterId == null || it.chapterId == chapterId }
        check(groups.isNotEmpty()) { "Nothing to export" }
        val title = groups.singleOrNull()?.title.takeIf { chapterId != null }
            ?: context.stringResource(MR.strings.book_notes_title)
        val text = exportBookNotes(groups, format, context.stringResource(MR.strings.book_bookmark))
        return exportFileName(title, format) to text
    }

    @Immutable
    data class State(
        /** Every book with something marked. */
        val groups: List<BookNotesGroup> = emptyList(),
        /** Those matching the filter. */
        val shown: List<BookNotesGroup> = emptyList(),
        val filter: BookNotesFilter = BookNotesFilter(),
        val loading: Boolean = true,
    )

    sealed interface Event {
        data class Deleted(val annotation: BookAnnotation) : Event
        data class Share(val uri: Uri, val format: BookNotesFormat) : Event
        data object Saved : Event
        data object ExportFailed : Event
    }

    private companion object {
        const val SHARE_DIRECTORY = "book_notes"
    }
}
