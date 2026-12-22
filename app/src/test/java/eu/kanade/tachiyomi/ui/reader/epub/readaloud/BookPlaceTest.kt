package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class BookPlaceTest {

    private val resources = listOf(
        listOf(BookPlace(1, 0.0), BookPlace(2, 0.25)),
        emptyList(),
        listOf(BookPlace(3, 0.5), BookPlace(4, 0.75)),
    )

    @Test
    fun `places a point between the positions around it`() {
        val place = placeInBook(resources, resource = 0, progression = 0.25)!!

        place.position shouldBe 1
        place.totalProgression shouldBe (0.125 plusOrMinus 1e-9)
    }

    @Test
    fun `runs up to the next resource that has positions, then to the end`() {
        placeInBook(resources, resource = 0, progression = 1.0) shouldBe BookPlace(2, 0.5)
        placeInBook(resources, resource = 2, progression = 1.0) shouldBe BookPlace(4, 1.0)
    }

    @Test
    fun `has no place for a resource without positions`() {
        placeInBook(resources, resource = 1, progression = 0.5) shouldBe null
        placeInBook(resources, resource = -1, progression = 0.5) shouldBe null
    }
}
