package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.junit.jupiter.api.Test

class ChapterAtTest {

    private fun chapter(start: Int) = BookChapter("", mockk(), depth = 0, startPosition = start, startProgression = 0f)

    private val chapters = listOf(chapter(3), chapter(10), chapter(10), chapter(20))

    @Test
    fun `finds the chapter and the pages left in it`() {
        chapterAt(chapters, position = 4, positionCount = 30) shouldBe ChapterPosition(0, 5)
        chapterAt(chapters, position = 20, positionCount = 30) shouldBe ChapterPosition(3, 10)
    }

    @Test
    fun `entries starting on one position count as the first of them`() {
        chapterAt(chapters, position = 12, positionCount = 30) shouldBe ChapterPosition(1, 7)
    }

    @Test
    fun `before the first entry there's no chapter`() {
        chapterAt(chapters, position = 1, positionCount = 30) shouldBe ChapterPosition(-1, 1)
    }

    @Test
    fun `a book without chapters counts to its end`() {
        chapterAt(emptyList(), position = 5, positionCount = 30) shouldBe ChapterPosition(-1, 25)
    }
}
