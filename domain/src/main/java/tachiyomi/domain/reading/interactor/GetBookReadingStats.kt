package tachiyomi.domain.reading.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import tachiyomi.domain.reading.repository.BookReadingSessionRepository
import tachiyomi.domain.reading.service.BookReadingStats
import tachiyomi.domain.reading.service.bookReadingStats
import kotlin.time.Clock

@Inject
class GetBookReadingStats(
    private val repository: BookReadingSessionRepository,
) {

    /** Figures as of each change, counting days in [timeZone] and weeks from [firstDayOfWeek]. */
    fun subscribe(timeZone: TimeZone, firstDayOfWeek: DayOfWeek): Flow<BookReadingStats> {
        return combine(repository.getAllAsFlow(), repository.getFinishedCountAsFlow()) { sessions, finished ->
            bookReadingStats(sessions, finished.toInt(), Clock.System.now(), timeZone, firstDayOfWeek)
        }
    }
}
