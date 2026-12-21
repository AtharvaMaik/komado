package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.publication.services.positionsByReadingOrder
import org.readium.r2.shared.publication.services.search.search
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.annotation.interactor.DeleteBookAnnotation
import tachiyomi.domain.annotation.interactor.GetBookAnnotations
import tachiyomi.domain.annotation.interactor.InsertBookAnnotation
import tachiyomi.domain.annotation.interactor.UpdateBookAnnotation
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalReadiumApi::class)
@AssistedInject
class EpubReaderViewModel(
    @Assisted savedState: SavedStateHandle,
    private val context: Context,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getManga: GetManga,
    private val getChapter: GetChapter,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val localSource: LocalSource,
    private val publicationOpener: EpubPublicationOpener,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
    private val getIncognitoState: GetIncognitoState,
    private val trackChapter: TrackChapter,
    private val trackPreferences: TrackPreferences,
    private val getBookAnnotations: GetBookAnnotations,
    private val insertBookAnnotation: InsertBookAnnotation,
    private val updateBookAnnotation: UpdateBookAnnotation,
    private val deleteBookAnnotation: DeleteBookAnnotation,
    val preferences: EpubReaderPreferences,
    val readerPreferences: ReaderPreferences,
) : ViewModel(),
    BookReaderActions {

    @AssistedFactory
    @ViewModelAssistedFactoryKey(EpubReaderViewModel::class)
    @ContributesIntoMap(AppScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): EpubReaderViewModel {
            return create(extras.createSavedStateHandle())
        }

        fun create(@Assisted savedState: SavedStateHandle): EpubReaderViewModel
    }

    private val mangaId = savedState.get<Long>(EXTRA_MANGA) ?: -1L
    private val chapterId = savedState.get<Long>(EXTRA_CHAPTER) ?: -1L

    val hasValidArgs = mangaId != -1L && chapterId != -1L

    private val mutableState = MutableStateFlow(State(pace = ReadingPace.parse(preferences.pace.get())))
    val state = mutableState.asStateFlow()

    private val commandChannel = Channel<Command>(Channel.UNLIMITED)
    val commands = commandChannel.receiveAsFlow()

    /** What the activity knows about the device that changes how the book is drawn. */
    private val device = MutableStateFlow(Device(systemDark = preferences.isNightMode(), landscape = false))

    val epubPreferences = combine(preferences.changes(), device) { _, current -> toEpubPreferences(current) }

    private var incognitoMode = false
    private var readStartTime: Instant? = null
    private var pendingProgressSave: Job? = null
    private var searchJob: Job? = null
    private var searchHighlightJob: Job? = null

    /** When the current position came on screen, for measuring the pace. */
    private var positionShownAt: TimeMark? = null

    /** Location changes until then come from a jump rather than from turning pages. */
    private var jumpSettlesAt: TimeMark? = null

    init {
        if (hasValidArgs) {
            viewModelScope.launch { init() }
        }
    }

    private suspend fun init() {
        try {
            withContext(Dispatchers.IO) { openBook() }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            mutableState.update { it.copy(error = e) }
            return
        }
        viewModelScope.launch {
            getBookAnnotations.subscribe(chapterId).collect { annotations ->
                mutableState.update { it.copy(annotations = annotations) }
            }
        }
        withContext(Dispatchers.IO) { findNeighbouringBooks() }
    }

    private suspend fun openBook() {
        val manga = getManga.await(mangaId) ?: error("Requested manga of id $mangaId not found")
        val chapter = getChapter.await(chapterId) ?: error("Requested chapter of id $chapterId not found")
        incognitoMode = getIncognitoState.await(manga.source)
        val format = localSource.getFormat(chapter.toSChapter())
        val file = (format as? Format.Epub)?.file ?: error("${chapter.url} is not an epub")
        val publication = publicationOpener.open(file)
        val initialLocator = getInitialLocator(chapter, publication)
        val positions = publication.positionsByReadingOrder()
        mutableState.update {
            it.copy(
                manga = manga,
                chapter = chapter,
                publication = publication,
                locator = initialLocator,
                positionCount = positions.sumOf { resource -> resource.size },
                chapters = buildChapters(publication, positions),
            )
        }
    }

    private fun buildChapters(publication: Publication, positions: List<List<Locator>>): List<BookChapter> {
        val resources = publication.readingOrder.map { it.href.toString() }
        fun chapter(link: org.readium.r2.shared.publication.Link, title: String, depth: Int): BookChapter? {
            val index = resources.indexOf(link.href.toString().substringBefore('#'))
            val start = positions.getOrNull(index)?.firstOrNull()?.locations ?: return null
            return BookChapter(
                title = title,
                link = link,
                depth = depth,
                startPosition = start.position ?: return null,
                startProgression = start.totalProgression?.toFloat() ?: 0f,
            )
        }

        fun flatten(
            links: List<org.readium.r2.shared.publication.Link>,
            depth: Int,
        ): List<BookChapter> = links.flatMap { link ->
            listOfNotNull(chapter(link, link.title.orEmpty(), depth)) + flatten(link.children, depth + 1)
        }

        return flatten(publication.tableOfContents, depth = 0).ifEmpty {
            publication.readingOrder.mapIndexedNotNull { index, link ->
                chapter(link, link.title ?: "${index + 1}", depth = 0)
            }
        }
    }

    private suspend fun findNeighbouringBooks() {
        val manga = state.value.manga ?: return
        val books = getChaptersByMangaId.await(mangaId, applyScanlatorFilter = true)
            .sortedWith(getChapterSort(manga, sortDescending = false))
        val index = books.indexOfFirst { it.id == chapterId }
        if (index == -1) return

        suspend fun List<Chapter>.firstTextBook() = firstOrNull { localSource.isTextBook(it.toSChapter()) }

        val next = books.drop(index + 1).firstTextBook()
        val previous = books.take(index).asReversed().firstTextBook()
        mutableState.update { it.copy(nextBook = next, previousBook = previous) }
    }

    private suspend fun getInitialLocator(chapter: Chapter, publication: Publication): Locator? {
        val savedLocator = preferences.locator(chapter.id).get()
            .takeIf { it.isNotEmpty() }
            ?.let { Locator.fromJSON(JSONObject(it)) }
        if (savedLocator != null) return savedLocator
        // Progress without a location, such as from a backup, is a percentage of the book
        if (chapter.read || chapter.lastPageRead <= 0) return null
        return publication.locateProgression(chapter.lastPageRead / 100.0)
    }

    fun onDeviceChange(systemDark: Boolean, landscape: Boolean) {
        device.value = Device(systemDark, landscape)
    }

    fun currentEpubPreferences(): EpubPreferences = toEpubPreferences(device.value)

    private fun toEpubPreferences(current: Device): EpubPreferences {
        return preferences.toEpubPreferences(current.systemDark, current.landscape)
    }

    fun onLocatorChange(locator: Locator) {
        val previousPosition = state.value.position
        val position = locator.locations.position ?: previousPosition
        val jumping = jumpSettlesAt?.hasPassedNow() == false
        if (position != previousPosition) {
            if (!jumping && position == previousPosition + 1) recordPace()
            positionShownAt = TimeSource.Monotonic.markNow()
        }
        mutableState.update {
            val turnedPage = !jumping && position != previousPosition
            it.copy(
                locator = locator,
                cardOpen = it.cardOpen && !turnedPage,
                jumpOrigin = it.jumpOrigin.takeUnless { turnedPage },
                selection = null,
            )
        }
        if (incognitoMode) return
        preferences.locator(chapterId).set(locator.toJSON().toString())
        pendingProgressSave?.cancel()
        pendingProgressSave = viewModelScope.launch {
            delay(PROGRESS_SAVE_DELAY)
            saveProgress()
        }
    }

    private fun recordPace() {
        val shownAt = positionShownAt ?: return
        val pace = state.value.pace.add(shownAt.elapsedNow())
        preferences.pace.set(pace.serialize())
        mutableState.update { it.copy(pace = pace) }
    }

    /** Stops timing the current position, as the reader isn't looking at it. */
    private fun interruptPace() {
        positionShownAt = null
    }

    private fun jump(locator: Locator) {
        jumpSettlesAt = TimeSource.Monotonic.markNow() + JUMP_SETTLE_TIME
        interruptPace()
        commandChannel.trySend(Command.Go(locator))
    }

    override fun navigateUp() {
        commandChannel.trySend(Command.Close)
    }

    override fun dismiss(): Boolean {
        val current = state.value
        when {
            current.selection != null -> cancelSelection()
            current.editingId != null -> mutableState.update { it.copy(editingId = null) }
            current.panel != null -> closePanel()
            current.cardOpen -> closeCard()
            current.search?.openedIndex != null -> endSearch()
            else -> return false
        }
        return true
    }

    fun toggleMenu() {
        interruptPace()
        mutableState.update { it.copy(menuVisible = !it.menuVisible) }
    }

    override fun openPanel(panel: Panel) {
        interruptPace()
        mutableState.update { it.copy(panel = panel, cardOpen = false, editingId = null, selection = null) }
    }

    override fun closePanel() {
        mutableState.update {
            // A search that was never followed to a result has nothing left to show
            val search = it.search?.takeIf { search -> search.openedIndex != null }
            it.copy(panel = null, search = search)
        }
    }

    override fun openCard() {
        interruptPace()
        mutableState.update { it.copy(cardOpen = true, panel = null) }
    }

    override fun closeCard() {
        mutableState.update { it.copy(cardOpen = false) }
    }

    override fun seek(progression: Float) {
        viewModelScope.launch {
            val target = state.value.publication?.locateProgression(progression.toDouble()) ?: return@launch
            mutableState.update { it.copy(jumpOrigin = it.jumpOrigin ?: it.locator) }
            jump(target)
        }
    }

    override fun returnFromJump() {
        val origin = state.value.jumpOrigin ?: return
        mutableState.update { it.copy(jumpOrigin = null) }
        jump(origin)
    }

    override fun goTo(chapter: BookChapter) {
        val publication = state.value.publication ?: return
        closePanel()
        val locator = publication.locatorFromLink(chapter.link) ?: return
        jump(locator)
    }

    override fun openBook(chapterId: Long) {
        commandChannel.trySend(Command.OpenBook(mangaId, chapterId))
    }

    override fun toggleBookmark() {
        val bookmark = state.value.bookmark
        if (bookmark != null) {
            deleteAnnotation(bookmark.id)
            return
        }
        val locator = state.value.locator ?: return
        addAnnotation(BookAnnotation.Type.BOOKMARK, locator, color = 0, note = "")
    }

    override fun highlight(locator: Locator, color: Int) {
        preferences.highlightColor.set(color)
        addAnnotation(BookAnnotation.Type.HIGHLIGHT, locator, color, note = "")
        cancelSelection()
    }

    override fun saveNote(locator: Locator, note: String) {
        if (note.isNotBlank()) {
            addAnnotation(BookAnnotation.Type.NOTE, locator, preferences.highlightColor.get(), note.trim())
        }
        cancelSelection()
    }

    private fun addAnnotation(type: BookAnnotation.Type, locator: Locator, color: Int, note: String) {
        val annotation = BookAnnotation(
            id = 0,
            chapterId = chapterId,
            type = type,
            locator = locator.toJSON().toString(),
            color = color,
            note = note,
            createdAt = Clock.System.now().toEpochMilliseconds(),
        )
        appScope.launch { insertBookAnnotation.await(annotation) }
    }

    /** The reader selected [locator]'s text and asked to highlight it or to write a note on it. */
    fun startSelection(locator: Locator, action: SelectionAction) {
        interruptPace()
        mutableState.update { it.copy(selection = Selection(locator, action), cardOpen = false, panel = null) }
    }

    override fun cancelSelection() {
        mutableState.update { it.copy(selection = null) }
    }

    override fun openAnnotation(annotationId: Long) {
        interruptPace()
        mutableState.update { it.copy(editingId = annotationId, cardOpen = false, panel = null) }
    }

    override fun updateAnnotation(annotationId: Long, color: Int, note: String) {
        val annotation = state.value.annotations.find { it.id == annotationId } ?: return
        preferences.highlightColor.set(color)
        val type = if (note.isBlank()) BookAnnotation.Type.HIGHLIGHT else BookAnnotation.Type.NOTE
        appScope.launch {
            updateBookAnnotation.await(annotation.copy(type = type, color = color, note = note.trim()))
        }
        mutableState.update { it.copy(editingId = null) }
    }

    override fun deleteAnnotation(annotationId: Long) {
        appScope.launch { deleteBookAnnotation.await(annotationId) }
        mutableState.update { it.copy(editingId = it.editingId.takeUnless { id -> id == annotationId }) }
    }

    override fun goToAnnotation(annotationId: Long) {
        val annotation = state.value.annotations.find { it.id == annotationId } ?: return
        val locator = Locator.fromJSON(JSONObject(annotation.locator)) ?: return
        closePanel()
        jump(locator)
    }

    override fun copyText(text: String) {
        commandChannel.trySend(Command.Copy(text))
    }

    override fun exportAnnotations() {
        val current = state.value
        val text = annotationsAsText(current.manga?.title.orEmpty(), current.annotations)
        commandChannel.trySend(Command.Share(text))
    }

    /** Selects [query]'s matches in the whole book, showing them as they're found. */
    override fun search(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            mutableState.update { it.copy(search = SearchState(query), searchHighlight = null) }
            return
        }
        mutableState.update { it.copy(search = SearchState(query, searching = true), searchHighlight = null) }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE)
            try {
                collectMatches(query)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
            }
            mutableState.update { it.copy(search = it.search?.copy(searching = false)) }
        }
    }

    private suspend fun collectMatches(query: String) = withContext(Dispatchers.Default) {
        val publication = state.value.publication ?: return@withContext
        val iterator = publication.search(query) ?: return@withContext
        val results = mutableListOf<SearchResult>()
        try {
            while (results.size < MAX_SEARCH_RESULTS) {
                val page = iterator.next().getOrNull() ?: break
                results += page.locators.map { locator -> searchResult(locator) }
                val found = results.toList()
                mutableState.update { it.copy(search = it.search?.copy(results = found)) }
            }
        } finally {
            iterator.close()
        }
    }

    private fun searchResult(locator: Locator): SearchResult {
        val resource = locator.href.toString()
        val chapterTitle = locator.title
            ?: state.value.chapters.lastOrNull { it.link.href.toString().substringBefore('#') == resource }?.title
        return SearchResult(
            chapterTitle = chapterTitle.orEmpty(),
            before = locator.text.before.orEmpty(),
            match = locator.text.highlight.orEmpty(),
            after = locator.text.after.orEmpty(),
            locator = locator,
        )
    }

    override fun openSearchResult(index: Int) {
        val result = state.value.search?.results?.getOrNull(index) ?: return
        mutableState.update {
            it.copy(
                panel = null,
                menuVisible = false,
                search = it.search?.copy(openedIndex = index),
                searchHighlight = result.locator,
            )
        }
        jump(result.locator)
        searchHighlightJob?.cancel()
        searchHighlightJob = viewModelScope.launch {
            delay(SEARCH_HIGHLIGHT_TIME)
            mutableState.update { it.copy(searchHighlight = null) }
        }
    }

    override fun endSearch() {
        searchJob?.cancel()
        searchHighlightJob?.cancel()
        mutableState.update { it.copy(search = null, searchHighlight = null, panel = null) }
    }

    fun restartReadTimer() {
        readStartTime = Clock.System.now()
        interruptPace()
    }

    /**
     * Saves the progress and the reading history on the app scope, so they're written even when the reader is closing.
     */
    fun saveHistory() {
        pendingProgressSave?.cancel()
        // Immediate so the read time is taken when the reader pauses
        appScope.launch(Dispatchers.Main.immediate) {
            saveProgress()
            if (incognitoMode) return@launch
            val endTime = Clock.System.now()
            val sessionReadDuration = readStartTime?.let { (endTime - it).inWholeMilliseconds } ?: 0
            readStartTime = null
            upsertHistory.await(HistoryUpdate(chapterId, endTime, sessionReadDuration))
        }
    }

    private suspend fun saveProgress() {
        if (incognitoMode) return
        val current = state.value
        val chapter = current.chapter ?: return
        val totalProgression = current.locator?.locations?.totalProgression ?: return
        val percent = (totalProgression * 100).roundToInt()
        // A short book's last page can start well before the end of it
        val atEnd = percent >= READ_PERCENT || current.atEnd
        val read = chapter.read || atEnd
        if (chapter.lastPageRead == percent && chapter.read == read) return

        mutableState.update { it.copy(chapter = chapter.copy(lastPageRead = percent, read = read)) }
        // The state already counts it as saved, so a save cancelled halfway would never be tried again
        withContext(NonCancellable) {
            updateChapter.await(
                ChapterUpdate(chapter.id) {
                    lastPageRead = percent
                    this.read = read
                },
            )
        }
        if (read && !chapter.read) updateTrackers(chapter)
    }

    private fun updateTrackers(chapter: Chapter) {
        if (!trackPreferences.autoUpdateTrack.get()) return
        // Finishing a book and leaving right away is common, so it outlives the reader
        appScope.launch { trackChapter.await(context, mangaId, chapter.chapterNumber) }
    }

    override fun onCleared() {
        state.value.publication?.close()
    }

    @Immutable
    data class State(
        val manga: Manga? = null,
        val chapter: Chapter? = null,
        val publication: Publication? = null,
        /** The location being read, where a recreated navigator starts. */
        val locator: Locator? = null,
        val positionCount: Int = 0,
        val chapters: List<BookChapter> = emptyList(),
        val error: Throwable? = null,
        val menuVisible: Boolean = false,
        val cardOpen: Boolean = false,
        val panel: Panel? = null,
        /** Where the reader was before jumping elsewhere in the book. */
        val jumpOrigin: Locator? = null,
        val annotations: List<BookAnnotation> = emptyList(),
        val selection: Selection? = null,
        /** The id of the highlight or note being looked at. */
        val editingId: Long? = null,
        val search: SearchState? = null,
        val searchHighlight: Locator? = null,
        val pace: ReadingPace = ReadingPace(),
        val nextBook: Chapter? = null,
        val previousBook: Chapter? = null,
    ) {
        val progress: Float
            get() = locator?.locations?.totalProgression?.toFloat() ?: 0f

        val position: Int
            get() = locator?.locations?.position ?: 1

        val atEnd: Boolean
            get() = positionCount > 0 && position >= positionCount

        val chapterPosition: ChapterPosition
            get() = chapterAt(chapters, position, positionCount)

        /** The bookmark on the page being read, if it has one. */
        val bookmark: BookAnnotation?
            get() {
                val current = locator ?: return null
                return annotations.find { annotation ->
                    if (annotation.type != BookAnnotation.Type.BOOKMARK) return@find false
                    val marked = Locator.fromJSON(JSONObject(annotation.locator))
                    marked?.href == current.href && marked.locations.position == current.locations.position
                }
            }
    }

    enum class Panel { APPEARANCE, CONTENTS, HIGHLIGHTS, SEARCH }

    enum class SelectionAction { HIGHLIGHT, NOTE }

    @Immutable
    data class Selection(val locator: Locator, val action: SelectionAction)

    @Immutable
    data class SearchState(
        val query: String,
        val results: List<SearchResult> = emptyList(),
        val searching: Boolean = false,
        /** The result gone to, whose neighbours can be stepped to from the page. */
        val openedIndex: Int? = null,
    )

    @Immutable
    data class SearchResult(
        val chapterTitle: String,
        val before: String,
        val match: String,
        val after: String,
        val locator: Locator,
    )

    sealed interface Command {
        data class Go(val locator: Locator) : Command
        data class OpenBook(val mangaId: Long, val chapterId: Long) : Command
        data class Copy(val text: String) : Command
        data class Share(val text: String) : Command
        data object Close : Command
    }

    private data class Device(val systemDark: Boolean, val landscape: Boolean)

    companion object {
        const val EXTRA_MANGA = "manga"
        const val EXTRA_CHAPTER = "chapter"

        private const val READ_PERCENT = 98
        private const val MAX_SEARCH_RESULTS = 500
        private val PROGRESS_SAVE_DELAY = 1.seconds
        private val JUMP_SETTLE_TIME = 1500.milliseconds
        private val SEARCH_DEBOUNCE = 300.milliseconds
        private val SEARCH_HIGHLIGHT_TIME = 3.seconds
    }
}

/** The bookmarks, highlights and notes of the book [title] as plain text, in the order they appear in it. */
private fun annotationsAsText(title: String, annotations: List<BookAnnotation>): String {
    val entries = annotations
        .mapNotNull { annotation ->
            val locator = Locator.fromJSON(JSONObject(annotation.locator)) ?: return@mapNotNull null
            annotation to locator
        }
        .sortedBy { (_, locator) -> locator.locations.totalProgression ?: 0.0 }
        .map { (annotation, locator) ->
            val percent = ((locator.locations.totalProgression ?: 0.0) * 100).roundToInt()
            buildString {
                append('[').append(listOfNotNull(locator.title, "$percent%").joinToString(" · ")).append(']')
                locator.text.highlight?.takeIf {
                    it.isNotBlank()
                }?.let { append('\n').append('“').append(it).append('”') }
                if (annotation.note.isNotEmpty()) append('\n').append(annotation.note)
            }
        }
    return (listOf(title) + entries).joinToString("\n\n")
}
