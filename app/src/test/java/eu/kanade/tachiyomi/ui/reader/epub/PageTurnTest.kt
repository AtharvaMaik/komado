package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PageTurnTest {

    private val curl = PageCurl(width = 1000f, radius = 100f)

    @Test
    fun `a page not turned yet lies flat`() {
        val fold = curl.foldAt(0f)
        curl.bend(0f, fold) shouldBe 0f
        curl.edge(fold) shouldBe 1000f
        curl.reach(fold) shouldBe 1000f
    }

    @Test
    fun `a turned page is off the screen`() {
        val fold = curl.foldAt(1f)
        curl.reach(fold) shouldBe 0f
        (curl.edge(fold) < 0f) shouldBe true
    }

    @Test
    fun `paper bends without a jump and folds back over itself`() {
        val fold = 500f
        val steps = (0..1000).map { curl.bend(it.toFloat(), fold) }
        steps.zipWithNext { a, b -> kotlin.math.abs(b - a) }.max() shouldBe (1f plusOrMinus 0.01f)
        curl.edge(fold) shouldBe (314.16f plusOrMinus 0.1f)
        curl.reach(fold) shouldBe 600f
    }

    @Test
    fun `the back shows past a quarter turn`() {
        curl.showsBack(x = 650f, fold = 500f) shouldBe false
        curl.showsBack(x = 660f, fold = 500f) shouldBe true
    }

    @Test
    fun `a slow drag turns the page once it's far enough`() {
        turnsPage(fraction = 0.2f, velocity = 0f, flick = 400f) shouldBe false
        turnsPage(fraction = 0.4f, velocity = 0f, flick = 400f) shouldBe true
    }

    @Test
    fun `a flick decides by its direction`() {
        turnsPage(fraction = 0.05f, velocity = 900f, flick = 400f) shouldBe true
        turnsPage(fraction = 0.8f, velocity = -900f, flick = 400f) shouldBe false
    }
}
