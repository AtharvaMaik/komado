package tachiyomi.data.annotation

import app.cash.sqldelight.async.coroutines.awaitAsList
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import tachiyomi.data.Database
import tachiyomi.data.subscribeToList
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.model.BookNote
import tachiyomi.domain.annotation.repository.BookAnnotationRepository

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class BookAnnotationRepositoryImpl(
    private val database: Database,
) : BookAnnotationRepository {

    override fun getByChapterIdAsFlow(chapterId: Long): Flow<List<BookAnnotation>> {
        return database.book_annotationQueries
            .getByChapterId(chapterId, ::mapAnnotation)
            .subscribeToList()
    }

    override fun getAllNotesAsFlow(): Flow<List<BookNote>> {
        return database.book_annotationQueries
            .getAllWithBooks { id, chapterId, type, locator, color, note, createdAt, mangaId, title, chapterName ->
                BookNote(
                    annotation = mapAnnotation(id, chapterId, type, locator, color, note, createdAt),
                    mangaId = mangaId,
                    entryTitle = title,
                    chapterName = chapterName,
                )
            }
            .subscribeToList()
    }

    override suspend fun getByMangaIds(mangaIds: List<Long>): List<BookAnnotation> {
        return database.book_annotationQueries
            .getByMangaIds(mangaIds, ::mapAnnotation)
            .awaitAsList()
    }

    private fun mapAnnotation(
        id: Long,
        chapterId: Long,
        type: Long,
        locator: String,
        color: Long,
        note: String,
        createdAt: Long,
    ) = BookAnnotation(
        id = id,
        chapterId = chapterId,
        type = BookAnnotation.Type.entries[type.toInt()],
        locator = locator,
        color = color.toInt(),
        note = note,
        createdAt = createdAt,
    )

    override suspend fun insert(annotation: BookAnnotation) {
        database.book_annotationQueries.insert(
            chapterId = annotation.chapterId,
            type = annotation.type.ordinal.toLong(),
            locator = annotation.locator,
            color = annotation.color.toLong(),
            note = annotation.note,
            createdAt = annotation.createdAt,
        )
    }

    override suspend fun update(annotation: BookAnnotation) {
        database.book_annotationQueries.update(
            type = annotation.type.ordinal.toLong(),
            color = annotation.color.toLong(),
            note = annotation.note,
            id = annotation.id,
        )
    }

    override suspend fun delete(id: Long) {
        database.book_annotationQueries.delete(id)
    }
}
