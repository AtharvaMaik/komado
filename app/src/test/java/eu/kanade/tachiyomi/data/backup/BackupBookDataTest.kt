package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupBookAnnotation
import eu.kanade.tachiyomi.data.backup.models.BackupBookSession
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.restore.restorers.BookDataRestorer
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.model.BookNote
import tachiyomi.domain.annotation.repository.BookAnnotationRepository
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.reading.model.BookReadingSession
import tachiyomi.domain.reading.repository.BookReadingSessionRepository

class BackupBookDataTest {

    /** The fields an app without the book ones reads, such as upstream Mihon. */
    @Serializable
    private class PlainBackup(@ProtoNumber(1) val manga: List<PlainManga> = emptyList())

    @Serializable
    private class PlainManga(
        @ProtoNumber(1) val source: Long,
        @ProtoNumber(2) val url: String,
        @ProtoNumber(3) val title: String = "",
        @ProtoNumber(16) val chapters: List<PlainChapter> = emptyList(),
    )

    @Serializable
    private class PlainChapter(
        @ProtoNumber(1) val url: String,
        @ProtoNumber(2) val name: String,
        @ProtoNumber(6) val lastPageRead: Long = 0,
    )

    private val annotations = mutableListOf<BookAnnotation>()
    private val sessions = mutableListOf<BookReadingSession>()
    private val preferenceStore = KeptPreferenceStore()
    private var storedPercent = 0

    private val mangaRepository = mockk<MangaRepository> {
        coEvery { getMangaByUrlAndSourceId("book", 0) } returns Manga.create().copy(id = 7, url = "book")
    }
    private val chapterRepository = mockk<ChapterRepository> {
        coEvery { getChapterByMangaId(7, false) } answers {
            listOf(Chapter.create().copy(id = 3, mangaId = 7, url = "book/a.epub", lastPageRead = storedPercent))
        }
    }
    private val annotationRepository = object : BookAnnotationRepository {
        override fun getByChapterIdAsFlow(chapterId: Long): Flow<List<BookAnnotation>> = emptyFlow()
        override fun getAllNotesAsFlow(): Flow<List<BookNote>> = emptyFlow()
        override suspend fun getByMangaIds(mangaIds: List<Long>) = annotations.toList()
        override suspend fun insert(annotation: BookAnnotation) {
            annotations += annotation.copy(id = annotations.size + 1L)
        }
        override suspend fun update(annotation: BookAnnotation) = Unit
        override suspend fun delete(id: Long) = Unit
    }
    private val sessionRepository = object : BookReadingSessionRepository {
        override fun getAllAsFlow(): Flow<List<BookReadingSession>> = emptyFlow()
        override fun getFinishedCountAsFlow(): Flow<Long> = emptyFlow()
        override suspend fun getByMangaIds(mangaIds: List<Long>) = sessions.toList()
        override suspend fun insert(session: BookReadingSession) {
            sessions += session
        }
    }
    private val preferences = EpubReaderPreferences(mockk(), preferenceStore, mockk(relaxed = true))
    private val restorer = BookDataRestorer(
        mangaRepository,
        chapterRepository,
        annotationRepository,
        sessionRepository,
        preferences,
    )

    private var position: String
        get() = preferences.locator(3).get()
        set(value) = preferences.locator(3).set(value)

    private fun locator(progression: Double) =
        """{"href":"c.xhtml","locations":{"totalProgression":$progression}}"""

    private fun bookManga(
        percent: Long = 40,
        place: String? = locator(0.4),
    ) = BackupManga(source = 0, url = "book", title = "Book").apply {
        chapters = listOf(
            BackupChapter(url = "book/a.epub", name = "a", lastPageRead = percent).apply {
                bookPosition = place
                bookAnnotations = listOf(
                    BackupBookAnnotation(0, locator(0.1), createdAt = 10),
                    BackupBookAnnotation(2, locator(0.2), color = 5, note = "why", createdAt = 11),
                )
            },
        )
        bookSessions = listOf(BackupBookSession("book/a.epub", 1000, 60_000, 4))
    }

    private fun roundTrip(manga: BackupManga): BackupManga {
        val bytes = ProtoBuf.encodeToByteArray(Backup.serializer(), Backup(listOf(manga)))
        return ProtoBuf.decodeFromByteArray(Backup.serializer(), bytes).backupManga.single()
    }

    @Test
    fun `book data survives a round trip`() {
        val restored = roundTrip(bookManga())

        val chapter = restored.chapters.single()
        chapter.bookPosition shouldBe locator(0.4)
        chapter.bookAnnotations shouldBe bookManga().chapters.single().bookAnnotations
        restored.bookSessions shouldBe bookManga().bookSessions
    }

    @Test
    fun `an app without the book fields still reads the backup`() {
        val bytes = ProtoBuf.encodeToByteArray(Backup.serializer(), Backup(listOf(bookManga())))

        val manga = ProtoBuf.decodeFromByteArray(PlainBackup.serializer(), bytes).manga.single()

        manga.title shouldBe "Book"
        manga.chapters.single().lastPageRead shouldBe 40
    }

    @Test
    fun `a backup from before the book fields restores as it did`() = runTest {
        val plain = PlainBackup(listOf(PlainManga(0, "book", "Book", listOf(PlainChapter("book/a.epub", "a", 0)))))
        val bytes = ProtoBuf.encodeToByteArray(PlainBackup.serializer(), plain)
        position = locator(0.3)

        val old = ProtoBuf.decodeFromByteArray(Backup.serializer(), bytes).backupManga
        restorer.restore(old)

        old.single().chapters.single().bookPosition shouldBe null
        old.single().bookSessions shouldBe emptyList()
        position shouldBe locator(0.3)
        annotations shouldBe emptyList()
        sessions shouldBe emptyList()
    }

    @Test
    fun `restoring twice adds nothing twice`() = runTest {
        storedPercent = 40
        val backup = listOf(roundTrip(bookManga()))

        restorer.restore(backup)
        restorer.restore(backup)

        annotations.map { it.type to it.createdAt } shouldBe
            listOf(BookAnnotation.Type.BOOKMARK to 10L, BookAnnotation.Type.NOTE to 11L)
        annotations.all { it.chapterId == 3L } shouldBe true
        sessions shouldBe listOf(BookReadingSession(3, 1000, 60_000, 4))
        position shouldBe locator(0.4)
    }

    @Test
    fun `a note edited since the backup isn't added again`() = runTest {
        annotations += BookAnnotation(1, 3, BookAnnotation.Type.HIGHLIGHT, locator(0.2), 9, "", createdAt = 11)
        annotations += BookAnnotation(2, 3, BookAnnotation.Type.BOOKMARK, locator(0.1), 0, "", createdAt = 99)

        restorer.restore(listOf(bookManga()))

        annotations.map { it.id } shouldBe listOf(1L, 2L)
    }

    @Test
    fun `keeps whichever place is further`() = runTest {
        storedPercent = 70
        position = locator(0.7)
        restorer.restore(listOf(bookManga(percent = 40)))
        position shouldBe locator(0.7)

        position = locator(0.2)
        storedPercent = 40
        restorer.restore(listOf(bookManga(percent = 40)))
        position shouldBe locator(0.4)
    }

    @Test
    fun `a place behind the merged progress isn't restored`() = runTest {
        // Read further here, with no exact place kept
        storedPercent = 80

        restorer.restore(listOf(bookManga(percent = 40)))

        position shouldBe ""
    }

    @Test
    fun `further progress without a place drops the older one`() = runTest {
        position = locator(0.2)
        storedPercent = 60

        restorer.restore(listOf(bookManga(percent = 60, place = null)))

        position shouldBe ""
    }
}

/** [InMemoryPreferenceStore] hands out a new preference each time, so this keeps the text ones. */
private class KeptPreferenceStore : PreferenceStore by InMemoryPreferenceStore() {

    private val strings = mutableMapOf<String, Preference<String>>()

    override fun getString(key: String, defaultValue: String): Preference<String> {
        return strings.getOrPut(key) { InMemoryPreferenceStore.InMemoryPreference(key, null, defaultValue) }
    }
}
