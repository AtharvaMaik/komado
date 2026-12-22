package eu.kanade.tachiyomi.ui.reader.epub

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
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.BookPlace
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.ReadAloudPlayer
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.ReadAloudState
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.SleepOption
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.placeInBook
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import mihon.feature.books.notes.EXTRA_BOOK_LOCATOR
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
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.font.interactor.GetCustomFonts
import tachiyomi.domain.font.model.CustomFont
import tachiyomi.domain.history.interactor.GetHistory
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
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getManga: GetManga,
    private val getChapter: GetChapter,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val localSource: LocalSource,
    private val publicationOpener: EpubPublicationOpener,
    private val saver: BookProgressSaver,
    private val readAloudPlayer: ReadAloudPlayer,
    private val getIncognitoState: GetIncognitoState,
    private val getHistory: GetHistory,
    private val getCustomFonts: GetCustomFonts,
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

    /** A note to open the book at, only the first time, as the reader can move on from there. */
    private val openAt = savedState.remove<String>(EXTRA_BOOK_LOCATOR)

    /** Whether the book was opened at a note and no page turned since, which keeps the place being read. */
    private var onlyLooking = openAt != null
    private var showingNote = openAt != null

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

    /** The pages turned since [readStartTime]. */
    private var positionsRead = 0
    private var pendingProgressSave: Job? = null
    private var searchJob: Job? = null
    private var searchHighlightJob: Job? = null

    /** When the current position came on screen, for measuring the pace. */
    private var positionShownAt: TimeMark? = null

    /** Location changes until then come from a jump rather than from turning pages. */
    private var jumpSettlesAt: TimeMark? = null

    /** Whether no page was turned since a jump, so being near the end doesn't mean the book was read. */
    private var onlyJumped = false

    /** The book's positions by resource, for placing a point reached by scrolling. */
    private var places: List<List<BookPlace>> = emptyList()

    /**
     * Whether reading aloud saved a position since the page was last turned by hand, which the page on screen mustn't
     * overwrite.
     */
    private var positionReadAloud = false

    /** Whether a page was turned by hand since reading aloud last spoke. */
    val pageTurnedSinceReadAloud get() = !positionReadAloud

    private var inFront = false

    /** How many days ago the book was last read, as it was opened. */
    private var daysAway = 0

    /** Whether the page the book opened at is still to be introduced by what came before it. */
    var isRecapDue = false
        private set

    init {
        if (hasValidArgs) {
            viewModelScope.launch {
                readAloudPlayer.state.collect { aloud ->
                    onReadAloudChange(aloud?.takeIf { it.chapterId == chapterId })
                }
            }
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
                val bookmarks = annotations
                    .filter { it.type == BookAnnotation.Type.BOOKMARK }
                    .mapNotNull { bookmark ->
                        Locator.fromJSON(JSONObject(bookmark.locator))?.let { PlacedBookmark(it, bookmark) }
                    }
                mutableState.update { it.copy(annotations = annotations, bookmarks = bookmarks) }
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
        val lastRead = getHistory.await(mangaId).find { it.chapterId == chapterId }?.readAt
        daysAway = lastRead?.let { (Clock.System.now() - it).inWholeDays.toInt() } ?: 0
        val customFonts = getCustomFonts.subscribe().first()
        val publication = publicationOpener.open(file, customFonts)
        val placeRead = getInitialLocator(chapter, publication)
        val note = openAt?.let { Locator.fromJSON(JSONObject(it)) }
        val positions = publication.positionsByReadingOrder()
        places = positions.map { resource ->
            resource.map { BookPlace(it.locations.position ?: 1, it.locations.totalProgression ?: 0.0) }
        }
        val isStarted = (placeRead?.locations?.position ?: 1) > 1
        isRecapDue = daysAway >= RECAP_AFTER_DAYS && note == null && isStarted
        mutableState.update {
            it.copy(
                manga = manga,
                chapter = chapter,
                publication = publication,
                locator = note ?: placeRead,
                jumpOrigin = placeRead.takeIf { note != null },
                customFonts = customFonts,
                positionCount = positions.sumOf { resource -> resource.size },
                chapters = bookChapters(publication, positions),
            )
        }
    }

    private suspend fun findNeighbouringBooks() {
        val manga = state.value.manga ?: return
        val books = getChaptersByMangaId.await(mangaId, applyScanlatorFilter = true)
            .sortedWith(getChapterSort(manga, sortDescending = false))
        val index = books.indexOfFirst { it.id == chapterId }
        if (index == -1) return

        suspend fun List<Chapter>.firstTextBook() = firstOrNull {
            try {
                localSource.isTextBook(it.toSChapter())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A damaged or missing file next to this one is only skipped
                logcat(LogPriority.WARN, e)
                false
            }
        }

        val next = books.drop(index + 1).firstTextBook()
        val previous = books.take(index).asReversed().firstTextBook()
        mutableState.update { it.copy(nextBook = next, previousBook = previous) }
    }

    private suspend fun getInitialLocator(chapter: Chapter, publication: Publication): Locator? {
        val savedLocator = preferences.locator(chapter.id).get()
            .takeIf { it.isNotEmpty() }
            ?.let { Locator.fromJSON(JSONObject(it)) }
        val outdated = isLocationOutdated(
            progression = savedLocator?.locations?.totalProgression,
            read = chapter.read,
            percent = chapter.lastPageRead,
        )
        if (outdated) return null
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
        return preferences.toEpubPreferences(current.systemDark, current.landscape, state.value.customFonts)
    }

    fun onLocatorChange(locator: Locator) {
        if (showingNote) {
            // The note coming on screen isn't a turned page
            showingNote = false
            jumpSettlesAt = TimeSource.Monotonic.markNow() + JUMP_SETTLE_TIME
        }
        val previousPosition = state.value.position
        val position = locator.locations.position ?: previousPosition
        val jumping = jumpSettlesAt?.hasPassedNow() == false
        val aloud = state.value.readAloud?.playing == true
        // Pages turned for the reader say nothing about how fast they read
        val byItself = aloud || state.value.handsFree?.running == true
        if (position != previousPosition) {
            if (!jumping && !byItself && position == previousPosition + 1) recordPace()
            positionShownAt = TimeSource.Monotonic.markNow()
        }
        val turnedPage = !jumping && position != previousPosition
        if (turnedPage) {
            onlyJumped = false
            onlyLooking = false
            // Further than this, a link was followed
            if (!aloud && position - previousPosition in 1..MAX_PAGE_STEP) positionsRead += position - previousPosition
        }
        mutableState.update {
            it.copy(
                locator = locator,
                heard = it.heard.takeIf { aloud },
                cardOpen = it.cardOpen && !turnedPage,
                recap = it.recap.takeUnless { turnedPage },
                jumpOrigin = it.jumpOrigin.takeUnless { turnedPage },
                selection = null,
            )
        }
        // While it reads aloud, the sentence is the position and the player saves it
        if (incognitoMode || aloud || onlyLooking) return
        positionReadAloud = false
        // A save already due takes the latest place, as scrolling without a stop would keep putting it off
        if (pendingProgressSave?.isActive == true) return
        pendingProgressSave = viewModelScope.launch {
            delay(PROGRESS_SAVE_DELAY)
            // From here on the place is read, so a page turned while it's written needs a save of its own
            pendingProgressSave = null
            saveProgress()
        }
    }

    private fun recordPace() {
        if (incognitoMode) return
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
        onlyJumped = true
        onlyLooking = false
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
            current.recap != null -> mutableState.update { it.copy(recap = null) }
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

    override fun shareQuote(annotationId: Long, color: Int) {
        val current = state.value
        val annotation = current.annotations.find { it.id == annotationId } ?: return
        val text = Locator.fromJSON(JSONObject(annotation.locator))?.text?.highlight ?: return
        val quote = Quote(
            text = text,
            title = current.manga?.title.orEmpty(),
            author = current.publication?.metadata?.authors.orEmpty().joinToString { it.name },
            color = color,
        )
        commandChannel.trySend(Command.ShareQuote(quote))
    }

    /** Shows what comes before [pageStart], the first thing on the page the book opened at after some days away. */
    suspend fun recap(pageStart: Locator) {
        val current = state.value
        val publication = current.publication ?: return
        val text = publication.textBefore(pageStart)
        if (!isRecapDue) return
        isRecapDue = false
        if (text.isBlank()) return
        mutableState.update {
            val isStillThere = it.position == current.position && it.isUndisturbed
            if (isStillThere) it.copy(recap = Recap(daysAway, text)) else it
        }
    }

    private val State.isUndisturbed: Boolean
        get() = panel == null && selection == null && editingId == null && handsFree == null && readAloud == null &&
            !cardOpen && !menuVisible

    fun onLayoutChange(rightToLeft: Boolean, scrollsDown: Boolean) {
        mutableState.update { it.copy(rightToLeft = rightToLeft, scrollsDown = scrollsDown) }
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
        inFront = true
        // Time spent listening is counted by the player
        readStartTime = Clock.System.now().takeUnless { state.value.readAloud?.playing == true }
        interruptPace()
    }

    /**
     * Saves the progress and the reading history on the app scope, so they're written even when the reader is closing.
     */
    fun saveHistory() {
        inFront = false
        pendingProgressSave?.cancel()
        // Immediate so the read time is taken when the reader pauses
        appScope.launch(Dispatchers.Main.immediate) { saveProgress() }
        recordReadTime()
    }

    private fun recordReadTime() {
        val since = readStartTime ?: return
        val positions = positionsRead
        readStartTime = null
        positionsRead = 0
        if (incognitoMode) return
        val duration = Clock.System.now() - since
        appScope.launch(Dispatchers.Main.immediate) { saver.recordHistory(chapterId, duration, positions) }
    }

    private suspend fun saveProgress() {
        if (incognitoMode || positionReadAloud || onlyLooking) return
        val current = state.value
        val locator = current.locator ?: return
        preferences.locator(chapterId).set(locator.toJSON().toString())
        val totalProgression = locator.locations.totalProgression ?: return
        saver.save(mangaId, chapterId, totalProgression, current.atEnd, canFinish = !onlyJumped)
    }

    private fun onReadAloudChange(aloud: ReadAloudState?) {
        val wasPlaying = state.value.readAloud?.playing == true
        val playing = aloud?.playing == true
        // It can end with the screen off, leaving the page where it was
        val heard = state.value.readAloud?.sentence.takeIf { aloud == null && positionReadAloud }
        mutableState.update {
            it.copy(readAloud = aloud, heard = heard ?: it.heard, locator = heard ?: it.locator)
        }
        if (playing) {
            positionReadAloud = true
            onlyLooking = false
            pendingProgressSave?.cancel()
        }
        if (playing && !wasPlaying) recordReadTime()
        if (!playing && wasPlaying && inFront) restartReadTimer()
    }

    override fun startReadAloud() {
        mutableState.update { it.copy(handsFree = null, cardOpen = false, panel = null) }
        commandChannel.trySend(Command.ReadAloud)
    }

    /** Starts reading from [from], the first thing on the page. */
    fun readAloudFrom(from: Locator, isBehind: suspend (Locator) -> Boolean) {
        pendingProgressSave?.cancel()
        appScope.launch(Dispatchers.Main.immediate) { saveProgress() }
        recordReadTime()
        readAloudPlayer.start(mangaId, chapterId, from, isBehind)
    }

    fun seekReadAloud(from: Locator, isBehind: suspend (Locator) -> Boolean) = readAloudPlayer.seek(from, isBehind)

    fun resumeReadAloud() = readAloudPlayer.play()

    override fun toggleReadAloud() {
        if (state.value.readAloud?.playing == true) {
            readAloudPlayer.pause()
        } else {
            commandChannel.trySend(Command.ResumeReadAloud)
        }
    }

    override fun previousSentence() = readAloudPlayer.previous()

    override fun nextSentence() = readAloudPlayer.next()

    override fun setReadAloudSpeed(speed: Float) = readAloudPlayer.setSpeed(speed)

    override fun setVoice(name: String) = readAloudPlayer.setVoice(name)

    override fun setSleepTimer(option: SleepOption) = readAloudPlayer.setSleepTimer(option)

    override fun stopReadAloud() = readAloudPlayer.stop()

    override fun startHandsFree() {
        if (state.value.readAloud != null) readAloudPlayer.stop()
        interruptPace()
        val handsFree = HandsFree(running = true, speed = preferences.handsFreeSpeed.get())
        mutableState.update {
            it.copy(handsFree = handsFree, menuVisible = false, panel = null, cardOpen = false)
        }
    }

    override fun toggleHandsFree() {
        interruptPace()
        mutableState.update {
            val handsFree = it.handsFree ?: return@update it
            val running = !handsFree.running
            it.copy(handsFree = handsFree.copy(running = running), menuVisible = it.menuVisible && !running)
        }
    }

    fun pauseHandsFree() {
        if (state.value.handsFree?.running != true) return
        interruptPace()
        mutableState.update { it.copy(handsFree = it.handsFree?.copy(running = false)) }
    }

    override fun changeHandsFreeSpeed(faster: Boolean) {
        val current = state.value.handsFree ?: return
        val changed = if (faster) current.faster() else current.slower()
        preferences.handsFreeSpeed.set(changed.speed)
        mutableState.update { it.copy(handsFree = changed) }
    }

    override fun stopHandsFree() {
        interruptPace()
        mutableState.update { it.copy(handsFree = null) }
    }

    /** Takes [progression] of the resource being scrolled, which the navigator only reports once scrolling stops. */
    fun onScrolled(progression: Double) {
        val publication = state.value.publication ?: return
        val current = state.value.locator ?: return
        val resource = publication.readingOrder.indexOfFirst { it.href.toString() == current.href.toString() }
        val place = placeInBook(places, resource, progression) ?: return
        onLocatorChange(
            Locator(
                href = current.href,
                mediaType = current.mediaType,
                title = current.title,
                locations = Locator.Locations(
                    progression = progression,
                    position = place.position,
                    totalProgression = place.totalProgression,
                ),
            ),
        )
    }

    /** Where the page's text starts and ends on the screen, in pixels. */
    fun onPageLayout(top: Int, bottom: Int) {
        mutableState.update { it.copy(pageTop = top, pageBottom = bottom) }
    }

    fun moveRuler(y: Float) {
        mutableState.update { it.copy(rulerY = y) }
    }

    /** Shows the brightness being dragged to, or nothing once [percent] is null. */
    fun showBrightness(percent: Int?) {
        mutableState.update { it.copy(brightnessShown = percent) }
    }

    override fun onCleared() {
        // Reading that was left paused ends with the reader, and reading that's going carries on
        if (state.value.readAloud?.playing == false) readAloudPlayer.stop()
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
        /** Whether the pages follow each other from right to left, as the navigator lays them out. */
        val rightToLeft: Boolean = false,
        val scrollsDown: Boolean = false,
        val chapters: List<BookChapter> = emptyList(),
        val error: Throwable? = null,
        val menuVisible: Boolean = false,
        val cardOpen: Boolean = false,
        /** Shown over the page when the book is opened after some days. */
        val recap: Recap? = null,
        val panel: Panel? = null,
        /** Where the reader was before jumping elsewhere in the book. */
        val jumpOrigin: Locator? = null,
        val annotations: List<BookAnnotation> = emptyList(),
        /** The bookmarks among [annotations], read once as the page on screen is looked up in them all the time. */
        val bookmarks: List<PlacedBookmark> = emptyList(),
        val selection: Selection? = null,
        /** The id of the highlight or note being looked at. */
        val editingId: Long? = null,
        val search: SearchState? = null,
        val searchHighlight: Locator? = null,
        val pace: ReadingPace = ReadingPace(),
        val nextBook: Chapter? = null,
        val previousBook: Chapter? = null,
        /** Reading of this book aloud, if it's on. */
        val readAloud: ReadAloudState? = null,
        /** The last sentence read aloud, once that has ended and until the page is turned. */
        val heard: Locator? = null,
        val handsFree: HandsFree? = null,
        val pageTop: Int = 0,
        val pageBottom: Int = 0,
        /** Where the reading ruler was last put, or null for the top of the page. */
        val rulerY: Float? = null,
        val brightnessShown: Int? = null,
        /** The reader's own fonts, as they were when the book was opened. */
        val customFonts: List<CustomFont> = emptyList(),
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
                return bookmarks.find { (marked) ->
                    marked.href == current.href && marked.locations.position == current.locations.position
                }?.annotation
            }
    }

    @Immutable
    data class PlacedBookmark(val locator: Locator, val annotation: BookAnnotation)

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
        data class ShareQuote(val quote: Quote) : Command
        data object ReadAloud : Command
        data object ResumeReadAloud : Command
        data object Close : Command
    }

    private data class Device(val systemDark: Boolean, val landscape: Boolean)

    companion object {
        const val EXTRA_MANGA = "manga"
        const val EXTRA_CHAPTER = "chapter"

        private const val MAX_SEARCH_RESULTS = 500

        /** The positions a page can cover, such as with small text or two columns. */
        private const val MAX_PAGE_STEP = 5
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
