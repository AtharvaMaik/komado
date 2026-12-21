package tachiyomi.data.annotation

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import tachiyomi.data.Database
import tachiyomi.data.subscribeToList
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.repository.BookAnnotationRepository

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class BookAnnotationRepositoryImpl(
    private val database: Database,
) : BookAnnotationRepository {

    override fun getByChapterIdAsFlow(chapterId: Long): Flow<List<BookAnnotation>> {
        return database.book_annotationQueries
            .getByChapterId(chapterId) { id, chapter, type, locator, color, note, createdAt ->
                BookAnnotation(
                    id = id,
                    chapterId = chapter,
                    type = BookAnnotation.Type.entries[type.toInt()],
                    locator = locator,
                    color = color.toInt(),
                    note = note,
                    createdAt = createdAt,
                )
            }
            .subscribeToList()
    }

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
