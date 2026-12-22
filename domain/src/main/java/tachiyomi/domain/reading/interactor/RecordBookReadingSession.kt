package tachiyomi.domain.reading.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.reading.model.BookReadingSession
import tachiyomi.domain.reading.repository.BookReadingSessionRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Inject
class RecordBookReadingSession(
    private val repository: BookReadingSessionRepository,
) {

    /** Sessions under [MINIMUM] aren't reading, such as a book opened by mistake. Don't call it in incognito mode. */
    suspend fun await(chapterId: Long, startedAt: Instant, duration: Duration, positionsRead: Int) {
        if (duration < MINIMUM) return
        repository.insert(
            BookReadingSession(
                chapterId = chapterId,
                startedAt = startedAt.toEpochMilliseconds(),
                durationMillis = duration.inWholeMilliseconds,
                positionsRead = positionsRead.coerceAtLeast(0),
            ),
        )
    }

    companion object {
        val MINIMUM = 10.seconds
    }
}
