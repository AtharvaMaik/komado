package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ReadingPaceTest {

    private fun paceOf(vararg seconds: Int) = seconds.fold(ReadingPace()) { pace, held -> pace.add(held.seconds) }

    @Test
    fun `averages the time positions were on screen`() {
        paceOf(10, 20, 30).millisPerPosition shouldBe 20_000.0
    }

    @Test
    fun `skims and breaks don't count`() {
        val pace = paceOf(10)

        pace.add(1.seconds) shouldBe pace
        pace.add(10.minutes) shouldBe pace
    }

    @Test
    fun `tells no time until enough was read`() {
        paceOf(10, 10, 10, 10).timeFor(3) shouldBe null
        paceOf(10, 10, 10, 10, 10).timeFor(3) shouldBe 30.seconds
    }

    @Test
    fun `survives being written and read`() {
        val pace = paceOf(10, 20)

        ReadingPace.parse(pace.serialize()) shouldBe pace
        ReadingPace.parse("") shouldBe ReadingPace()
        ReadingPace.parse("nonsense") shouldBe ReadingPace()
    }
}
