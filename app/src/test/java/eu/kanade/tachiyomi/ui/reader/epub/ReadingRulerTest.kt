package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReadingRulerTest {

    private val ruler = ReadingRuler(top = 100f, bottom = 1100f, height = 100f)

    @Test
    fun `follows a tap`() {
        ruler.centreAt(400f) shouldBe 400f
    }

    @Test
    fun `stays on the page`() {
        ruler.centreAt(0f) shouldBe 150f
        ruler.centreAt(2000f) shouldBe 1050f
        ruler.first() shouldBe 150f
        ruler.last() shouldBe 1050f
    }

    @Test
    fun `knows what it covers`() {
        ruler.covers(centre = 400f, y = 440f) shouldBe true
        ruler.covers(centre = 400f, y = 460f) shouldBe false
    }

    @Test
    fun `a band taller than the page sits at its top`() {
        ReadingRuler(top = 0f, bottom = 50f, height = 100f).centreAt(30f) shouldBe 50f
    }

    @Test
    fun `is as tall as its lines`() {
        rulerHeight(lines = 2, fontSize = 10, lineHeight = 15, scaledDensity = 2f) shouldBe 96f
    }
}
