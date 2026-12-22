package eu.kanade.tachiyomi.ui.reader.epub

import kotlinx.datetime.LocalTime

private const val EVENING_WARMTH = 40
private const val MINUTES_IN_HOUR = 60
private const val EVENING_STARTS = 19 * MINUTES_IN_HOUR
private const val NIGHT_STARTS = 22 * MINUTES_IN_HOUR
private const val NIGHT_ENDS = 6 * MINUTES_IN_HOUR
private const val MORNING_ENDS = 7 * MINUTES_IN_HOUR

/** How warm the page is at [time], as a percentage: rising through the evening and gone again in the morning. */
fun eveningWarmth(time: LocalTime): Int {
    val minute = time.hour * MINUTES_IN_HOUR + time.minute
    val share = when {
        minute >= NIGHT_STARTS || minute < NIGHT_ENDS -> 1f
        minute >= EVENING_STARTS -> (minute - EVENING_STARTS) / (NIGHT_STARTS - EVENING_STARTS).toFloat()
        minute < MORNING_ENDS -> (MORNING_ENDS - minute) / (MORNING_ENDS - NIGHT_ENDS).toFloat()
        else -> 0f
    }
    return (EVENING_WARMTH * share).toInt()
}
