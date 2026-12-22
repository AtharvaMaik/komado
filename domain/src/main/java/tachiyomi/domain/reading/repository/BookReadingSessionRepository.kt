package tachiyomi.domain.reading.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.reading.model.BookReadingSession

interface BookReadingSessionRepository {

    fun getAllAsFlow(): Flow<List<BookReadingSession>>

    /** The number of books read to the end among those with a session. */
    fun getFinishedCountAsFlow(): Flow<Long>

    suspend fun getByMangaIds(mangaIds: List<Long>): List<BookReadingSession>

    /** A session of the same chapter and start is already stored, so it's left as it is. */
    suspend fun insert(session: BookReadingSession)
}
