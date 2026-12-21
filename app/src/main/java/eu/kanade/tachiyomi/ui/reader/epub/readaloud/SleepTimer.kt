package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** When reading aloud should end by itself. */
sealed interface SleepOption {
    data object Off : SleepOption
    data class After(val minutes: Int) : SleepOption
    data object EndOfChapter : SleepOption

    companion object {
        val CHOICES = listOf(Off, After(15), After(30), After(60), EndOfChapter)
    }
}

/**
 * The sleep timer. [now] is a clock that keeps running while the device sleeps.
 */
class SleepTimer(private val now: () -> Duration) {
    var option: SleepOption = SleepOption.Off
        private set

    private var endsAt: Duration? = null
    private var chapter = 0

    /** Starts the timer for [option], with [currentChapter] being read. */
    fun set(option: SleepOption, currentChapter: Int) {
        this.option = option
        chapter = currentChapter
        endsAt = (option as? SleepOption.After)?.let { now() + it.minutes.minutes }
    }

    /** The time left of a timed option, or null for the others. */
    fun remaining(): Duration? = endsAt?.let { (it - now()).coerceAtLeast(Duration.ZERO) }

    /** Whether to stop rather than read a sentence of [nextChapter]. */
    fun isOver(nextChapter: Int): Boolean = when (option) {
        SleepOption.Off -> false
        is SleepOption.After -> remaining() == Duration.ZERO
        SleepOption.EndOfChapter -> nextChapter > chapter
    }
}
