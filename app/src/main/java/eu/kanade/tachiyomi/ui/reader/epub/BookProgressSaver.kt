package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.service.TrackPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mihon.core.metro.AppCoroutineScope
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.reading.interactor.RecordBookReadingSession
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * Writes how far a book was read, for the reader and for reading aloud. Writes take turns, so neither can undo the
 * other halfway.
 */
@Inject
@SingleIn(AppScope::class)
class BookProgressSaver(
    private val context: Context,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getChapter: GetChapter,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
    private val recordBookReadingSession: RecordBookReadingSession,
    private val trackChapter: TrackChapter,
    private val trackPreferences: TrackPreferences,
) {
    private val mutex = Mutex()

    /**
     * Saves [totalProgression] of the book, between 0 and 1. [atEnd] is whether its last page is showing. Being near
     * the end only marks the book as read if it [canFinish], as a look at the last chapter doesn't.
     */
    suspend fun save(
        mangaId: Long,
        chapterId: Long,
        totalProgression: Double,
        atEnd: Boolean,
        canFinish: Boolean = true,
    ) {
        // A save cancelled halfway, as by the reader closing, would be lost
        withContext(NonCancellable) {
            mutex.withLock {
                val chapter = getChapter.await(chapterId) ?: return@withLock
                val percent = (totalProgression * 100).roundToInt()
                // A short book's last page can start well before the end of it
                val read = chapter.read || (canFinish && (percent >= READ_PERCENT || atEnd))
                if (chapter.lastPageRead == percent && chapter.read == read) return@withLock
                updateChapter.await(
                    ChapterUpdate(chapter.id) {
                        lastPageRead = percent
                        this.read = read
                    },
                )
                if (read && !chapter.read && trackPreferences.autoUpdateTrack.get()) {
                    // Finishing a book and leaving right away is common, so it outlives the caller
                    appScope.launch { trackChapter.await(context, mangaId, chapter.chapterNumber) }
                }
            }
        }
    }

    /** Records time spent in the book, with the [positionsRead] by turning pages, which listening doesn't. */
    suspend fun recordHistory(chapterId: Long, readFor: Duration, positionsRead: Int = 0) {
        withContext(NonCancellable) {
            val now = Clock.System.now()
            upsertHistory.await(HistoryUpdate(chapterId, now, readFor.inWholeMilliseconds))
            recordBookReadingSession.await(chapterId, now - readFor, readFor, positionsRead)
        }
    }

    private companion object {
        const val READ_PERCENT = 98
    }
}

/**
 * Whether a saved location at [progression] of the book, between 0 and 1, was left behind by progress since reset, as by
 * marking the book as unread.
 */
fun isLocationOutdated(progression: Double?, read: Boolean, percent: Int): Boolean =
    !read && percent == 0 && (progression ?: 0.0) >= 0.01
