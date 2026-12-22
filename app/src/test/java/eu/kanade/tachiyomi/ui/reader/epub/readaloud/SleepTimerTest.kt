package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class SleepTimerTest {

    private var now = 100.minutes
    private val timer = SleepTimer { now }

    @Test
    fun `is never over while off`() {
        now += 1000.minutes

        timer.isOver(nextChapter = 7) shouldBe false
        timer.remaining() shouldBe null
    }

    @Test
    fun `is over once its minutes have passed`() {
        timer.set(SleepOption.After(15), currentChapter = 0)

        now += 14.minutes
        timer.isOver(nextChapter = 0) shouldBe false
        timer.remaining() shouldBe 1.minutes
        now += 2.minutes

        timer.isOver(nextChapter = 0) shouldBe true
        timer.remaining() shouldBe Duration.ZERO
    }

    @Test
    fun `end of chapter is over at the next chapter, not on going back`() {
        timer.set(SleepOption.EndOfChapter, currentChapter = 2)

        timer.isOver(nextChapter = 2) shouldBe false
        timer.isOver(nextChapter = 1) shouldBe false
        timer.isOver(nextChapter = 3) shouldBe true
    }

    @Test
    fun `turning it off forgets the time`() {
        timer.set(SleepOption.After(15), currentChapter = 0)
        timer.set(SleepOption.Off, currentChapter = 0)
        now += 20.minutes

        timer.isOver(nextChapter = 0) shouldBe false
    }
}
