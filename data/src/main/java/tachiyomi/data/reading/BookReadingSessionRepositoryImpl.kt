package tachiyomi.data.reading

import app.cash.sqldelight.async.coroutines.awaitAsList
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import tachiyomi.data.Database
import tachiyomi.data.subscribeToList
import tachiyomi.data.subscribeToOne
import tachiyomi.domain.reading.model.BookReadingSession
import tachiyomi.domain.reading.repository.BookReadingSessionRepository

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class BookReadingSessionRepositoryImpl(
    private val database: Database,
) : BookReadingSessionRepository {

    override fun getAllAsFlow(): Flow<List<BookReadingSession>> {
        return database.book_reading_sessionQueries
            .getAll(::mapSession)
            .subscribeToList()
    }

    override fun getFinishedCountAsFlow(): Flow<Long> {
        return database.book_reading_sessionQueries
            .getFinishedCount()
            .subscribeToOne()
    }

    override suspend fun getByMangaIds(mangaIds: List<Long>): List<BookReadingSession> {
        return database.book_reading_sessionQueries
            .getByMangaIds(mangaIds, ::mapSession)
            .awaitAsList()
    }

    override suspend fun insert(session: BookReadingSession) {
        database.book_reading_sessionQueries.insert(
            chapterId = session.chapterId,
            startedAt = session.startedAt,
            duration = session.durationMillis,
            positionsRead = session.positionsRead.toLong(),
        )
    }

    private fun mapSession(chapterId: Long, startedAt: Long, duration: Long, positionsRead: Long) =
        BookReadingSession(
            chapterId = chapterId,
            startedAt = startedAt,
            durationMillis = duration,
            positionsRead = positionsRead.toInt(),
        )
}
