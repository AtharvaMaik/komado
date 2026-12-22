package eu.kanade.tachiyomi.ui.reader.epub

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Scrolling or turning pages without touching the screen. */
@Immutable
data class HandsFree(val running: Boolean, val speed: Int) {
    fun faster() = copy(speed = (speed + 1).coerceAtMost(SPEEDS.last))

    fun slower() = copy(speed = (speed - 1).coerceAtLeast(SPEEDS.first))

    companion object {
        val SPEEDS = 1..10

        private val PAGE_SECONDS = intArrayOf(90, 70, 55, 45, 35, 28, 22, 17, 13, 10)
        private val SCROLL_DP = intArrayOf(7, 10, 14, 19, 25, 32, 41, 52, 66, 84)

        /** How long a page stays up at [speed]. */
        fun pageTime(speed: Int): Duration = PAGE_SECONDS[speed.coerceIn(SPEEDS) - 1].seconds

        /** How far the text moves in a second at [speed]. */
        fun scrollDpPerSecond(speed: Int): Int = SCROLL_DP[speed.coerceIn(SPEEDS) - 1]
    }
}

/** Says when the next page is due. */
class PageTimer {
    private var shown = Duration.ZERO

    /** Counts [elapsed] towards a page that stays up for [pageTime], returning whether it's time to turn it. */
    fun advance(elapsed: Duration, pageTime: Duration): Boolean {
        shown += elapsed
        if (shown < pageTime) return false
        shown = Duration.ZERO
        return true
    }

    fun reset() {
        shown = Duration.ZERO
    }
}

/**
 * Turns a speed into whole pixels for each frame, keeping the fractions, so slow scrolling stays even.
 */
class ScrollAccumulator {
    private var carried = 0.0

    fun step(elapsed: Duration, pixelsPerSecond: Float): Int {
        // A stall shouldn't come out as a jump
        val seconds = elapsed.coerceAtMost(MAX_STEP).inWholeMicroseconds / 1_000_000.0
        carried += seconds * pixelsPerSecond
        val whole = carried.toInt()
        carried -= whole
        return whole
    }

    private companion object {
        val MAX_STEP = 0.1.seconds
    }
}
