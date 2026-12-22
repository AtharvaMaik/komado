package tachiyomi.domain.annotation

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.model.BookNote
import tachiyomi.domain.annotation.service.BookNotesFilter
import tachiyomi.domain.annotation.service.BookNotesFormat
import tachiyomi.domain.annotation.service.BookPlace
import tachiyomi.domain.annotation.service.exportBookNotes
import tachiyomi.domain.annotation.service.exportFileName
import tachiyomi.domain.annotation.service.filterBookNotes
import tachiyomi.domain.annotation.service.groupBookNotes
import tachiyomi.domain.annotation.service.parseBookPlace

@Execution(ExecutionMode.CONCURRENT)
class BookNotesTest {

    private val yellow = 0xFFF2C94C.toInt()
    private val green = 0xFF7BC67E.toInt()

    private fun locator(progression: Double, quote: String? = null) = buildString {
        append("""{"href":"c.xhtml","type":"application/xhtml+xml","title":"One",""")
        append(""""locations":{"totalProgression":$progression}""")
        if (quote != null) append(""","text":{"highlight":"$quote"}""")
        append('}')
    }

    private fun note(
        id: Long,
        chapterId: Long = 1,
        type: BookAnnotation.Type = BookAnnotation.Type.HIGHLIGHT,
        progression: Double = 0.5,
        quote: String? = "quote $id",
        color: Int = yellow,
        note: String = "",
        title: String = "Sea",
        chapter: String = title,
    ) = BookNote(
        BookAnnotation(id, chapterId, type, locator(progression, quote), color, note, createdAt = id),
        mangaId = 1,
        entryTitle = title,
        chapterName = chapter,
    )

    @Test
    fun `reads what a locator marks`() {
        parseBookPlace(locator(0.25, "a line")) shouldBe BookPlace("a line", "One", 0.25)
        parseBookPlace("not json") shouldBe BookPlace()
        parseBookPlace("""{"title":null,"text":[1]}""") shouldBe BookPlace()
    }

    @Test
    fun `books are sorted by title and their notes by place`() {
        val groups = groupBookNotes(
            listOf(
                note(1, progression = 0.9),
                note(2, progression = 0.1),
                note(3, chapterId = 2, title = "Series", chapter = "Volume 2"),
                note(4, chapterId = 3, title = "apple"),
            ),
        )

        groups.map { it.title } shouldBe listOf("apple", "Sea", "Series · Volume 2")
        groups[1].notes.map { it.note.annotation.id } shouldBe listOf(2L, 1L)
    }

    @Test
    fun `filters by kind, colour and text`() {
        val groups = groupBookNotes(
            listOf(
                note(1, color = yellow),
                note(2, type = BookAnnotation.Type.NOTE, color = green, note = "Remember the lamp"),
                note(3, type = BookAnnotation.Type.BOOKMARK, quote = null, color = 0),
                note(4, chapterId = 2, title = "Harbour"),
            ),
        )
        fun ids(filter: BookNotesFilter) = filterBookNotes(groups, filter)
            .flatMap { group -> group.notes.map { it.note.annotation.id } }

        ids(BookNotesFilter()) shouldBe listOf(4L, 1L, 2L, 3L)
        ids(BookNotesFilter(type = BookAnnotation.Type.BOOKMARK)) shouldBe listOf(3L)
        ids(BookNotesFilter(color = green)) shouldBe listOf(2L)
        ids(BookNotesFilter(query = "LAMP")) shouldBe listOf(2L)
        // A book's title finds all that's in it
        ids(BookNotesFilter(query = "harb")) shouldBe listOf(4L)
        ids(BookNotesFilter(query = "nothing")) shouldBe emptyList()
    }

    @Test
    fun `csv quotes fields and defuses formulas`() {
        val groups = groupBookNotes(
            listOf(
                note(1, quote = "=cmd()", note = "He said \"no\", twice"),
                note(2, type = BookAnnotation.Type.NOTE, progression = 0.6, note = "+1\nsecond, line"),
                note(3, progression = 0.7, note = "@SUM(A1)", title = "Sea"),
                note(4, progression = 0.8, note = "-2"),
            ),
        )

        val csv = exportBookNotes(groups, BookNotesFormat.CSV, "Bookmark")

        csv shouldStartWith
            "\uFEFF\"Book\",\"Section\",\"Type\",\"Progress\",\"Highlight\",\"Note\",\"Color\",\"Created\"\r\n"
        csv shouldContain "\"'=cmd()\",\"He said \"\"no\"\", twice\""
        csv shouldContain "\"'+1\nsecond, line\""
        csv shouldContain "\"'@SUM(A1)\""
        csv shouldContain "\"'-2\""
        csv shouldContain "\"#F2C94C\""
    }

    @Test
    fun `markdown keeps book text from becoming formatting`() {
        val groups = groupBookNotes(
            listOf(note(1, quote = "# not a *heading* <b>", note = "- not a list", title = "A [book]")),
        )

        val markdown = exportBookNotes(groups, BookNotesFormat.MARKDOWN, "Bookmark")

        markdown shouldStartWith "# A \\[book\\]\n"
        markdown shouldContain "**One · 50%**"
        markdown shouldContain "> \\# not a \\*heading\\* \\<b\\>"
        markdown shouldContain "\\- not a list"
    }

    @Test
    fun `markdown keeps code fences and indents in a note from swallowing the rest`() {
        val groups = groupBookNotes(listOf(note(1, note = "~~~\n    indented")))
        val markdown = exportBookNotes(groups, BookNotesFormat.MARKDOWN, "Bookmark")

        markdown shouldContain "\n\\~\\~\\~\nindented"
    }

    @Test
    fun `text lists every book`() {
        val groups = groupBookNotes(
            listOf(
                note(1, note = "mine"),
                note(2, chapterId = 2, type = BookAnnotation.Type.BOOKMARK, quote = null, title = "Tide"),
            ),
        )

        exportBookNotes(groups, BookNotesFormat.TEXT, "Bookmark") shouldBe
            "Sea\n\n[One · 50%]\n“quote 1”\nmine\n\n\nTide\n\n[One · 50%]\nBookmark\n"
    }

    @Test
    fun `file names leave out what file systems refuse`() {
        exportFileName("A/B: what?\n..", BookNotesFormat.CSV) shouldBe "A B what.csv"
        exportFileName("///", BookNotesFormat.MARKDOWN) shouldBe "notes.md"
    }
}
