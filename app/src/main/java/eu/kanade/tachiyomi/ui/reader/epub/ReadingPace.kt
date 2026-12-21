package eu.kanade.tachiyomi.ui.reader.epub

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * A moving average of the time a position of a book takes to read.
 */
data class ReadingPace(val millisPerPosition: Double = 0.0, val samples: Int = 0) {

    /** The pace after a position was on screen for [held]. Skims and breaks don't count. */
    fun add(held: Duration): ReadingPace {
        if (held !in MIN_HELD..MAX_HELD) return this
        // A plain average until there's enough to weigh the recent ones more
        val weight = 1.0 / minOf(samples + 1, WINDOW)
        val average = millisPerPosition + (held.inWholeMilliseconds - millisPerPosition) * weight
        return ReadingPace(average, samples + 1)
    }

    /** The time [positions] take, or null until enough of them have been read. */
    fun timeFor(positions: Int): Duration? {
        if (samples < MIN_SAMPLES) return null
        return (millisPerPosition * positions).toLong().milliseconds
    }

    fun serialize(): String = "$millisPerPosition:$samples"

    companion object {
        const val MIN_SAMPLES = 5
        private const val WINDOW = 20
        private val MIN_HELD = 3.seconds
        private val MAX_HELD = 3.minutes

        fun parse(value: String): ReadingPace {
            val millis = value.substringBefore(':').toDoubleOrNull() ?: return ReadingPace()
            val samples = value.substringAfter(':').toIntOrNull() ?: return ReadingPace()
            return ReadingPace(millis, samples)
        }
    }
}
