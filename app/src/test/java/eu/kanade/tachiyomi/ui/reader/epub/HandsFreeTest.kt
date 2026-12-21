package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class HandsFreeTest {

    @Test
    fun `speed stays within its range`() {
        HandsFree(running = true, speed = 10).faster().speed shouldBe 10
        HandsFree(running = true, speed = 1).slower().speed shouldBe 1
        HandsFree(running = true, speed = 4).faster().speed shouldBe 5
    }

    @Test
    fun `a faster speed shows pages for less time and scrolls further`() {
        HandsFree.SPEEDS.zipWithNext().forEach { (slow, fast) ->
            (HandsFree.pageTime(fast) < HandsFree.pageTime(slow)) shouldBe true
            (HandsFree.scrollDpPerSecond(fast) > HandsFree.scrollDpPerSecond(slow)) shouldBe true
        }
    }

    @Test
    fun `a page is due once its time has passed, then the next starts over`() {
        val timer = PageTimer()

        timer.advance(6.seconds, 10.seconds) shouldBe false
        timer.advance(4.seconds, 10.seconds) shouldBe true
        timer.advance(6.seconds, 10.seconds) shouldBe false
    }

    @Test
    fun `resetting the page timer gives the page its whole time again`() {
        val timer = PageTimer()
        val _ = timer.advance(9.seconds, 10.seconds)

        timer.reset()

        timer.advance(9.seconds, 10.seconds) shouldBe false
    }

    @Test
    fun `slow scrolling adds up fractions of a pixel`() {
        val accumulator = ScrollAccumulator()

        val moved = List(100) { accumulator.step(10.milliseconds, pixelsPerSecond = 16f) }

        moved.sum() shouldBe 16
        moved.max() shouldBe 1
    }

    @Test
    fun `a stall doesn't come out as a jump`() {
        ScrollAccumulator().step(5.seconds, pixelsPerSecond = 100f) shouldBe 10
    }
}
