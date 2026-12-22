package mihon.core.archive

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

class EpubReaderTest {

    private val prose = "<html><body><p>${"The boat came in low. ".repeat(20)}</p></body></html>"
    private val picture = "<html><body><img src=\"../images/p%201.jpg\"/></body></html>"

    /** A book of [pages], linked to with [href] and with the elements of its package called with [prefix]. */
    private fun book(
        pages: List<String>,
        prefix: String = "",
        coverHref: String = "images/cover.jpg",
        href: (Int) -> String = { "text/$it.xhtml" },
    ): EpubReader {
        val items = pages.indices.joinToString("") {
            """<${prefix}item id="p$it" href="${href(it)}" media-type="application/xhtml+xml"/>"""
        }
        val cover = """<${prefix}item id="c" href="$coverHref" media-type="image/jpeg" properties="cover-image"/>"""
        val spine = pages.indices.joinToString("") { """<${prefix}itemref idref="p$it"/>""" }
        val packageDocument = "<${prefix}package><${prefix}manifest>$items$cover</${prefix}manifest>" +
            "<${prefix}spine>$spine</${prefix}spine></${prefix}package>"
        val files = mapOf(
            "META-INF/container.xml" to "<container><rootfile full-path=\"OPS/book.opf\"/></container>",
            "OPS/book.opf" to packageDocument,
            "OPS/images/cover.jpg" to "",
            "OPS/images/p 1.jpg" to "",
        ) + pages.withIndex().associate { (index, page) -> "OPS/${href(index).replace("%20", " ")}" to page }
        val archive = mockk<ArchiveReader> {
            every { getInputStream(any()) } answers { files[firstArg<String>()]?.byteInputStream() }
        }
        return EpubReader(archive)
    }

    @Test
    fun `prose is a text book, whatever its cover and links look like`() {
        book(listOf(picture, prose, prose, prose, picture)).isTextBook() shouldBe true
        book(listOf(picture, prose)).isTextBook() shouldBe true
        book(listOf(prose, prose, prose), href = { "text/chapter%20$it.xhtml" }).isTextBook() shouldBe true
        book(listOf(prose, prose, prose), prefix = "opf:").isTextBook() shouldBe true
    }

    @Test
    fun `short poems without images are a text book`() {
        val poem = "<html><body><p>So much depends</p></body></html>"
        book(listOf(poem, poem, poem, poem)).isTextBook() shouldBe true
    }

    @Test
    fun `pages of images aren't one because of a colophon`() {
        book(List(8) { picture } + prose).isTextBook() shouldBe false
        book(listOf(picture)).isTextBook() shouldBe false
    }

    @Test
    fun `a declared cover that isn't there falls back to the first image`() {
        book(listOf(picture), coverHref = "images/gone.jpg").getCoverImage() shouldBe "OPS/images/p 1.jpg"
        book(listOf(picture)).getCoverImage() shouldBe "OPS/images/cover.jpg"
    }
}
