package eu.kanade.tachiyomi.ui.reader.epub

import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.service.TrackPreferences
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.reading.interactor.RecordBookReadingSession
import kotlin.time.Duration.Companion.minutes

class BookProgressSaverTest {

    private var stored = Chapter.create().copy(id = 1, mangaId = 1)
    private val writing = CompletableDeferred<Unit>().apply { complete(Unit) }

    private val getChapter = mockk<GetChapter> { coEvery { await(1) } answers { stored } }
    private val trackChapter = mockk<TrackChapter>(relaxed = true)
    private val trackPreferences = mockk<TrackPreferences> { every { autoUpdateTrack.get() } returns true }

    private val recordBookReadingSession = mockk<RecordBookReadingSession>(relaxed = true)

    private fun saver(untilWritten: CompletableDeferred<Unit> = writing) = BookProgressSaver(
        context = mockk(),
        appScope = CoroutineScope(Dispatchers.Unconfined),
        getChapter = getChapter,
        updateChapter = mockk<UpdateChapter> {
            coEvery { await(any<ChapterUpdate>()) } coAnswers {
                untilWritten.await()
                val update = firstArg<ChapterUpdate>()
                stored = stored.copy(
                    read = update.read ?: stored.read,
                    lastPageRead = update.lastPageRead ?: stored.lastPageRead,
                )
            }
        },
        upsertHistory = mockk(relaxed = true),
        recordBookReadingSession = recordBookReadingSession,
        trackChapter = trackChapter,
        trackPreferences = trackPreferences,
    )

    @Test
    fun `finishing marks the book as read and tells the trackers once`() = runBlocking {
        val saver = saver()
        saver.save(1, 1, 0.985, atEnd = false)
        saver.save(1, 1, 1.0, atEnd = true)
        stored.read shouldBe true
        coVerify(exactly = 1) { trackChapter.await(any(), 1, any()) }
    }

    @Test
    fun `a look at the end after a jump saves the place but doesn't finish the book`() = runBlocking {
        saver().save(1, 1, 1.0, atEnd = true, canFinish = false)
        stored.lastPageRead shouldBe 100
        stored.read shouldBe false
        coVerify(exactly = 0) { trackChapter.await(any(), any(), any()) }
    }

    @Test
    fun `going back in a finished book keeps it read`() = runBlocking {
        stored = stored.copy(read = true, lastPageRead = 100)
        saver().save(1, 1, 0.2, atEnd = false)
        stored.read shouldBe true
        stored.lastPageRead shouldBe 20
    }

    @Test
    fun `a save cancelled halfway, as by closing the reader, is still written`() = runBlocking {
        val untilWritten = CompletableDeferred<Unit>()
        val saver = saver(untilWritten)
        val job = launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) { saver.save(1, 1, 0.4, atEnd = false) }
        job.cancel()
        untilWritten.complete(Unit)
        job.cancelAndJoin()
        stored.lastPageRead shouldBe 40
    }

    @Test
    fun `time in the book counts towards its statistics with the pages turned`() = runBlocking {
        saver().recordHistory(1, 10.minutes, positionsRead = 12)
        saver().recordHistory(1, 20.minutes)
        coVerify(exactly = 1) { recordBookReadingSession.await(1, any(), 10.minutes, 12) }
        coVerify(exactly = 1) { recordBookReadingSession.await(1, any(), 20.minutes, 0) }
    }

    @Test
    fun `a book marked as unread starts over`() {
        isLocationOutdated(progression = 0.99, read = false, percent = 0) shouldBe true
        isLocationOutdated(progression = 0.4, read = false, percent = 40) shouldBe false
        isLocationOutdated(progression = 0.004, read = false, percent = 0) shouldBe false
        isLocationOutdated(progression = 0.3, read = true, percent = 0) shouldBe false
    }
}
