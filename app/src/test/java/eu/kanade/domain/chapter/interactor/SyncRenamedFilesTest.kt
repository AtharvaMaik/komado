package eu.kanade.domain.chapter.interactor

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.repository.BookAnnotationRepository
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource

class SyncRenamedFilesTest {

    private val repository = mockk<ChapterRepository>(relaxed = true)
    private val annotations = mockk<BookAnnotationRepository> { coEvery { getByMangaIds(any()) } returns emptyList() }
    private val source = mockk<Source> { every { id } returns LocalSource.ID }
    private val manga = Manga.create().copy(id = 1, title = "Shelf", source = LocalSource.ID)
    private val removed = slot<List<Long>>()

    private val sync = SyncChaptersWithSource(
        downloadManager = mockk(relaxed = true) { every { getQueuedDownloadOrNull(any()) } returns null },
        downloadProvider = mockk(relaxed = true) { every { isChapterDirNameChanged(any(), any()) } returns false },
        chapterRepository = repository,
        bookAnnotationRepository = annotations,
        shouldUpdateDbChapter = mockk { coEvery { await(any(), any()) } returns false },
        updateManga = mockk(relaxed = true),
        getExcludedScanlators = mockk { coEvery { await(any<Long>()) } returns emptySet() },
        libraryPreferences = mockk { every { markDuplicateReadChapterAsRead.get() } returns emptySet() },
    )

    private fun stored(id: Long, url: String, name: String) =
        Chapter.create().copy(id = id, mangaId = 1, url = url, name = name)

    private fun listed(url: String, name: String) = SChapter.create().also {
        it.url = url
        it.name = name
    }

    private fun sync(stored: List<Chapter>, listed: List<SChapter>): List<Long> = runBlocking {
        coEvery { repository.getChapterByMangaId(1, any()) } returns stored
        coEvery { repository.updateFromRemote(capture(removed), any(), any()) } returns emptyList()
        val _ = sync.await(listed, manga, source)
        if (removed.isCaptured) removed.captured else emptyList()
    }

    @Test
    fun `a renamed book keeps its chapter`() {
        sync(
            stored = listOf(stored(1, "Shelf/a.epub", "The Lantern Coast"), stored(2, "Shelf/b.epub", "Other")),
            listed = listOf(listed("Shelf/new.epub", "The Lantern Coast"), listed("Shelf/b.epub", "Other")),
        ).shouldBeEmpty()
        coVerify(exactly = 1) { repository.updateUrl(1, "Shelf/new.epub") }
    }

    @Test
    fun `another book in its place doesn't take it over`() {
        sync(
            stored = listOf(stored(1, "Shelf/a.epub", "The Lantern Coast")),
            listed = listOf(listed("Shelf/b.epub", "Another Story")),
        ) shouldContainExactly listOf(1L)
        coVerify(exactly = 0) { repository.updateUrl(any(), any()) }
    }

    @Test
    fun `a missing book with notes keeps its chapter`() {
        val note = mockk<BookAnnotation> { every { chapterId } returns 1 }
        coEvery { annotations.getByMangaIds(listOf(1)) } returns listOf(note)
        sync(
            stored = listOf(stored(1, "Shelf/a.epub", "The Lantern Coast"), stored(2, "Shelf/b.epub", "Other")),
            listed = listOf(listed("Shelf/c.epub", "Another Story")),
        ) shouldContainExactly listOf(2L)
    }

    @Test
    fun `books that can't be told apart aren't matched`() {
        sync(
            stored = listOf(stored(1, "Shelf/a.epub", "Untitled"), stored(2, "Shelf/b.epub", "Untitled")),
            listed = listOf(listed("Shelf/c.epub", "Untitled"), listed("Shelf/d.epub", "Untitled")),
        ) shouldContainExactly listOf(1L, 2L)
        coVerify(exactly = 0) { repository.updateUrl(any(), any()) }
    }
}
