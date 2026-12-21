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
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.core.metro.AppCoroutineScope
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.publication.services.positions
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalReadiumApi::class)
@AssistedInject
class EpubReaderViewModel(
    @Assisted savedState: SavedStateHandle,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getManga: GetManga,
    private val getChapter: GetChapter,
    private val localSource: LocalSource,
    private val publicationOpener: EpubPublicationOpener,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
    private val getIncognitoState: GetIncognitoState,
    val preferences: EpubReaderPreferences,
    val readerPreferences: ReaderPreferences,
) : ViewModel() {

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

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    val epubPreferences: StateFlow<EpubPreferences> = preferences.epubPreferences()
        .stateIn(viewModelScope, SharingStarted.Eagerly, preferences.toEpubPreferences())

    private var incognitoMode = false
    private var readStartTime: Instant? = null
    private var pendingProgressSave: Job? = null

    init {
        if (hasValidArgs) {
            viewModelScope.launch { init() }
        }
    }

    private suspend fun init() = withContext(Dispatchers.IO) {
        try {
            val manga = getManga.await(mangaId) ?: error("Requested manga of id $mangaId not found")
            val chapter = getChapter.await(chapterId) ?: error("Requested chapter of id $chapterId not found")
            incognitoMode = getIncognitoState.await(manga.source)
            val publication = openPublication(chapter)
            val initialLocator = getInitialLocator(chapter, publication)
            val positionCount = publication.positions().size
            mutableState.update {
                it.copy(
                    manga = manga,
                    chapter = chapter,
                    publication = publication,
                    locator = initialLocator,
                    positionCount = positionCount,
                )
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            mutableState.update { it.copy(error = e) }
        }
    }

    private suspend fun openPublication(chapter: Chapter): Publication {
        val format = localSource.getFormat(chapter.toSChapter())
        val file = (format as? Format.Epub)?.file ?: error("${chapter.url} is not an epub")
        return publicationOpener.open(file)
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

    fun onLocatorChange(locator: Locator) {
        mutableState.update { it.copy(locator = locator) }
        if (incognitoMode) return
        preferences.locator(chapterId).set(locator.toJSON().toString())
        pendingProgressSave?.cancel()
        pendingProgressSave = viewModelScope.launch {
            delay(PROGRESS_SAVE_DELAY)
            saveProgress()
        }
    }

    /**
     * Returns the location at [progression] of the whole book, between 0 and 1.
     */
    suspend fun locate(progression: Float): Locator? {
        return state.value.publication?.locateProgression(progression.toDouble())
    }

    fun toggleMenu() {
        mutableState.update { it.copy(menuVisible = !it.menuVisible) }
    }

    fun showMenu(visible: Boolean) {
        mutableState.update { it.copy(menuVisible = visible) }
    }

    fun openDialog(dialog: Dialog) {
        mutableState.update { it.copy(dialog = dialog) }
    }

    fun closeDialog() {
        mutableState.update { it.copy(dialog = null) }
    }

    fun restartReadTimer() {
        readStartTime = Clock.System.now()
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
        val chapter = state.value.chapter ?: return
        val totalProgression = state.value.locator?.locations?.totalProgression ?: return
        val percent = (totalProgression * 100).roundToInt()
        val read = chapter.read || percent >= READ_PERCENT
        if (chapter.lastPageRead == percent && chapter.read == read) return

        mutableState.update { it.copy(chapter = chapter.copy(lastPageRead = percent, read = read)) }
        updateChapter.await(
            ChapterUpdate(chapter.id) {
                lastPageRead = percent
                this.read = read
            },
        )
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
        val error: Throwable? = null,
        val menuVisible: Boolean = false,
        val dialog: Dialog? = null,
    ) {
        val progress: Float
            get() = locator?.locations?.totalProgression?.toFloat() ?: 0f

        val tableOfContents: List<Link>
            get() = publication?.tableOfContents.orEmpty()
    }

    sealed interface Dialog {
        data object Contents : Dialog
        data object Settings : Dialog
    }

    companion object {
        const val EXTRA_MANGA = "manga"
        const val EXTRA_CHAPTER = "chapter"

        private const val READ_PERCENT = 98
        private val PROGRESS_SAVE_DELAY = 1.seconds
    }
}
