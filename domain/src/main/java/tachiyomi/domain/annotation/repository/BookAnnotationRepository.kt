package tachiyomi.domain.annotation.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.model.BookNote

interface BookAnnotationRepository {

    fun getByChapterIdAsFlow(chapterId: Long): Flow<List<BookAnnotation>>

    /** Every annotation of every book. */
    fun getAllNotesAsFlow(): Flow<List<BookNote>>

    suspend fun getByMangaIds(mangaIds: List<Long>): List<BookAnnotation>

    /** Stores [annotation] under a new id, ignoring the one it has. */
    suspend fun insert(annotation: BookAnnotation)

    suspend fun update(annotation: BookAnnotation)

    suspend fun delete(id: Long)
}
