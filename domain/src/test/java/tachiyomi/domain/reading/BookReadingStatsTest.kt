package tachiyomi.domain.reading

import io.kotest.matchers.shouldBe
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.reading.interactor.RecordBookReadingSession
import tachiyomi.domain.reading.model.BookReadingSession
import tachiyomi.domain.reading.repository.BookReadingSessionRepository
import tachiyomi.domain.reading.service.bookReadingStats
import tachiyomi.domain.reading.service.pagesPerHour
import tachiyomi.domain.reading.service.readMillisByDay
import tachiyomi.domain.reading.service.streak
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Execution(ExecutionMode.CONCURRENT)
class BookReadingStatsTest {

    private val berlin = TimeZone.of("Europe/Berlin")

    private fun at(text: String, zone: TimeZone = berlin) = LocalDateTime.parse(text).toInstant(zone)

    private fun session(start: Instant, millis: Long, positions: Int = 0) =
        BookReadingSession(1, start.toEpochMilliseconds(), millis, positions)

    private fun date(text: String) = LocalDate.parse(text)

    @Test
    fun `a session past midnight counts towards both days`() {
        val days = readMillisByDay(listOf(session(at("2026-03-10T23:50"), 30.minutes.inWholeMilliseconds)), berlin)

        days shouldBe mapOf(
            date("2026-03-10") to 10.minutes.inWholeMilliseconds,
            date("2026-03-11") to 20.minutes.inWholeMilliseconds,
        )
    }

    @Test
    fun `the day clocks go forward is 23 hours long`() {
        val start = at("2026-03-29T00:00")

        val days = readMillisByDay(listOf(session(start, 24.hours.inWholeMilliseconds)), berlin)

        days shouldBe mapOf(
            date("2026-03-29") to 23.hours.inWholeMilliseconds,
            date("2026-03-30") to 1.hours.inWholeMilliseconds,
        )
    }

    @Test
    fun `the day clocks go back is 25 hours long`() {
        val start = at("2026-10-25T00:00")

        val days = readMillisByDay(listOf(session(start, 25.hours.inWholeMilliseconds)), berlin)

        days shouldBe mapOf(date("2026-10-25") to 25.hours.inWholeMilliseconds)
    }

    @Test
    fun `clocks set back at midnight keep every minute`() {
        // Chile's clocks go from 24 00 back to 23 00
        val santiago = TimeZone.of("America/Santiago")
        val start = at("2026-04-04T22:00", santiago)

        val days = readMillisByDay(listOf(session(start, 5.hours.inWholeMilliseconds)), santiago)

        days.values.sum() shouldBe 5.hours.inWholeMilliseconds
        days.keys shouldBe setOf(date("2026-04-04"), date("2026-04-05"))
    }

    @Test
    fun `a streak survives a day not read yet`() {
        val today = date("2026-03-30")

        streak(setOf(date("2026-03-28"), date("2026-03-29")), today) shouldBe 2
        streak(setOf(date("2026-03-28"), date("2026-03-29"), today), today) shouldBe 3
        streak(setOf(date("2026-03-28")), today) shouldBe 0
        streak(emptySet(), today) shouldBe 0
    }

    @Test
    fun `a streak counts across a change of clocks`() {
        val sessions = listOf("2026-03-28T23:30", "2026-03-29T12:00", "2026-03-30T00:05")
            .map { session(at(it), 60.seconds.inWholeMilliseconds) }

        val stats = bookReadingStats(sessions, 0, at("2026-03-30T08:00"), berlin, DayOfWeek.MONDAY)

        stats.streakDays shouldBe 3
    }

    @Test
    fun `today, this week and in all`() {
        val minute = 1.minutes.inWholeMilliseconds
        val sessions = listOf(
            session(at("2026-03-01T10:00"), 40 * minute),
            // A Sunday, the week before one starting on Monday
            session(at("2026-03-08T10:00"), 20 * minute),
            session(at("2026-03-09T10:00"), 5 * minute),
            session(at("2026-03-11T10:00"), 7 * minute),
        )
        val now = at("2026-03-11T20:00")

        val fromMonday = bookReadingStats(sessions, 2, now, berlin, DayOfWeek.MONDAY)
        val fromSunday = bookReadingStats(sessions, 2, now, berlin, DayOfWeek.SUNDAY)

        fromMonday.todayMillis shouldBe 7 * minute
        fromMonday.weekMillis shouldBe 12 * minute
        fromMonday.totalMillis shouldBe 72 * minute
        fromMonday.booksFinished shouldBe 2
        fromSunday.weekMillis shouldBe 32 * minute
    }

    @Test
    fun `the heatmap covers 12 weeks ending with this one`() {
        val sessions = listOf(session(at("2026-03-11T10:00"), 90_000))

        val stats = bookReadingStats(sessions, 0, at("2026-03-11T20:00"), berlin, DayOfWeek.MONDAY)

        stats.heatmapStart shouldBe date("2025-12-22")
        stats.heatmap.size shouldBe 84
        // Wednesday of the last week, with the rest of the week still to come
        stats.heatmap[79] shouldBe 90_000L
        stats.heatmap.drop(80) shouldBe listOf(null, null, null, null)
    }

    @Test
    fun `pace leaves out sessions that turned no pages`() {
        val half = 30.minutes.inWholeMilliseconds
        val start = at("2026-03-11T10:00")

        pagesPerHour(listOf(session(start, half, positions = 20), session(start, half))) shouldBe 40
        pagesPerHour(listOf(session(start, half))) shouldBe null
        pagesPerHour(emptyList()) shouldBe null
    }

    @Test
    fun `sessions under ten seconds aren't recorded`() = runTest {
        val repository = mockk<BookReadingSessionRepository>(relaxed = true)
        val record = RecordBookReadingSession(repository)
        val start = Instant.fromEpochMilliseconds(1000)

        record.await(1, start, 9.seconds, 3)
        coVerify(exactly = 0) { repository.insert(any()) }

        record.await(1, start, 10.seconds, -1)
        coVerify(exactly = 1) { repository.insert(BookReadingSession(1, 1000, 10_000, 0)) }
    }
}
