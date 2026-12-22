package tachiyomi.domain.reading.service

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import tachiyomi.domain.reading.model.BookReadingSession
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

const val HEATMAP_WEEKS = 12

/**
 * @property heatmap The time read on each day of the last [HEATMAP_WEEKS] weeks, starting at [heatmapStart], a first
 * day of the week. Days still to come are null.
 * @property pagesPerHour Null until a session has moved through any pages.
 */
data class BookReadingStats(
    val todayMillis: Long,
    val weekMillis: Long,
    val totalMillis: Long,
    val booksFinished: Int,
    val streakDays: Int,
    val heatmapStart: LocalDate,
    val heatmap: List<Long?>,
    val pagesPerHour: Int?,
) {
    val isEmpty: Boolean
        get() = totalMillis == 0L
}

fun bookReadingStats(
    sessions: List<BookReadingSession>,
    booksFinished: Int,
    now: Instant,
    timeZone: TimeZone,
    firstDayOfWeek: DayOfWeek,
): BookReadingStats {
    val today = now.toLocalDateTime(timeZone).date
    val days = readMillisByDay(sessions, timeZone)
    val weekStart = startOfWeek(today, firstDayOfWeek)
    val heatmapStart = weekStart.minus(HEATMAP_WEEKS - 1, DateTimeUnit.WEEK)
    return BookReadingStats(
        todayMillis = days[today] ?: 0L,
        weekMillis = days.filterKeys { it in weekStart..today }.values.sum(),
        totalMillis = sessions.sumOf { it.durationMillis },
        booksFinished = booksFinished,
        streakDays = streak(days.keys, today),
        heatmapStart = heatmapStart,
        heatmap = List(HEATMAP_WEEKS * 7) { offset ->
            val day = heatmapStart.plus(offset, DateTimeUnit.DAY)
            if (day > today) null else days[day] ?: 0L
        },
        pagesPerHour = pagesPerHour(sessions),
    )
}

/**
 * The time read on each day in [timeZone]. A session running past midnight counts towards both days, and a day can be
 * 23 or 25 hours long where clocks change.
 */
fun readMillisByDay(sessions: List<BookReadingSession>, timeZone: TimeZone): Map<LocalDate, Long> {
    val days = mutableMapOf<LocalDate, Long>()
    sessions.forEach { session ->
        var from = Instant.fromEpochMilliseconds(session.startedAt)
        val end = from + session.durationMillis.milliseconds
        while (from < end) {
            val day = from.toLocalDateTime(timeZone).date
            val midnight = day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)
            // Clocks set back at midnight repeat the last hour after the next day has already started once
            val dayEnd = if (midnight > from) midnight else from + 1.hours
            val until = minOf(end, dayEnd)
            days[day] = (days[day] ?: 0L) + (until - from).inWholeMilliseconds
            from = until
        }
    }
    return days
}

fun startOfWeek(day: LocalDate, firstDayOfWeek: DayOfWeek): LocalDate {
    val daysIn = (day.dayOfWeek.isoDayNumber - firstDayOfWeek.isoDayNumber + 7) % 7
    return day.minus(daysIn, DateTimeUnit.DAY)
}

/** Days read in a row up to [today]. A day not read yet doesn't break the streak until it's over. */
fun streak(daysRead: Set<LocalDate>, today: LocalDate): Int {
    var day = if (today in daysRead) today else today.minus(1, DateTimeUnit.DAY)
    var count = 0
    while (day in daysRead) {
        count++
        day = day.minus(1, DateTimeUnit.DAY)
    }
    return count
}

/** Sessions that moved through no pages say nothing about speed, so they're left out. */
fun pagesPerHour(sessions: List<BookReadingSession>): Int? {
    val moving = sessions.filter { it.positionsRead > 0 }
    val millis = moving.sumOf { it.durationMillis }
    if (millis <= 0L) return null
    return (moving.sumOf { it.positionsRead } * 1.hours.inWholeMilliseconds.toDouble() / millis).roundToInt()
}
