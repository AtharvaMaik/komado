package mihon.feature.books.importing

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.jupiter.api.Test
import tachiyomi.source.local.BookIdentity
import tachiyomi.source.local.isSameBook
import tachiyomi.source.local.readBookIdentity

class BookIdentityTest {

    private val book = BookIdentity("urn:isbn:9780141439518", "Emma", "Jane Austen", 1000)

    private fun read(metadata: String): BookIdentity {
        val xml = """<package unique-identifier="uid"><metadata>$metadata</metadata></package>"""
        return readBookIdentity(Jsoup.parse(xml, "", Parser.xmlParser()), "file name", 1000)
    }

    @Test
    fun `reads the identifier the package names as unique`() {
        val identity = read(
            """
            <dc:identifier>calibre:1234567890</dc:identifier>
            <dc:identifier id="uid">urn:isbn:9780141439518</dc:identifier>
            <dc:title>Emma</dc:title>
            <dc:creator>Jane Austen</dc:creator>
            """,
        )

        identity shouldBe book
    }

    @Test
    fun `a book without details goes by its file name, and a template identifier is ignored`() {
        val identity = read("""<dc:identifier id="uid">BookId</dc:identifier>""")

        identity.identifier.shouldBeNull()
        identity.title shouldBe "file name"
        identity.author.shouldBeNull()
    }

    @Test
    fun `the same identifier is the same book whatever its details`() {
        isSameBook(book, book.copy(title = "Emma, retitled")).shouldBeTrue()
        isSameBook(book, book.copy(size = 2000)).shouldBeFalse()
    }

    @Test
    fun `without a shared identifier title, author and size all have to match`() {
        val other = book.copy(identifier = null)

        isSameBook(book, other.copy(title = "EMMA")).shouldBeTrue()
        isSameBook(book, other.copy(title = "Persuasion")).shouldBeFalse()
        isSameBook(book, other.copy(author = "Someone else")).shouldBeFalse()
        isSameBook(book, other.copy(size = 1001)).shouldBeFalse()
    }

    @Test
    fun `two books without identifiers aren't the same for lacking them`() {
        val first = book.copy(identifier = null)

        isSameBook(first, first.copy(title = "Persuasion")).shouldBeFalse()
    }
}
