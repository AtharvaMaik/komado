package mihon.data.book

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.model.BookSection
import mihon.domain.book.service.chooseBookFile
import mihon.domain.book.service.mergeEditions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class BookFeedParserTest {

    private fun fixture(name: String): ByteArray {
        return javaClass.getResourceAsStream("/books/$name")!!.use { it.readBytes() }
    }

    @Test
    fun `reads Gutenberg's front page as sections`() {
        val feed = parseBookFeed(fixture("gutenberg_root.xml"), "https://www.gutenberg.org/ebooks.opds/")

        feed.title shouldBe "Project Gutenberg"
        feed.books.shouldBeEmpty()
        feed.sections.map { it.title } shouldBe listOf("Popular", "Latest", "Random")
        feed.sections.first().url shouldBe "https://www.gutenberg.org/ebooks/search.opds/?sort_order=downloads"
        feed.searchDescriptionUrl shouldBe "https://www.gutenberg.org/catalog/osd-books.xml"
    }

    @Test
    fun `reads Gutenberg's book rows as books with a cover and a details page`() {
        val feed = parseBookFeed(
            fixture("gutenberg_search.xml"),
            "https://www.gutenberg.org/ebooks/search.opds/?query=austen",
        )

        feed.nextUrl shouldBe "https://www.gutenberg.org/ebooks/search.opds/?query=austen&start_index=26"
        feed.sections.map { it.title } shouldBe listOf("Authors", "Subjects")
        val book = feed.books.first()
        book.title shouldBe "Pride and Prejudice"
        book.authors shouldBe listOf("Jane Austen")
        book.detailUrl shouldBe "https://www.gutenberg.org/ebooks/1342.opds"
        book.coverUrl shouldBe "https://www.gutenberg.org/cache/epub/1342/pg1342.cover.medium.jpg"
        book.needsDetails shouldBe true
    }

    @Test
    fun `merges Gutenberg's editions and prefers EPUB 3 with images`() {
        val feed = parseBookFeed(fixture("gutenberg_book.xml"), "https://www.gutenberg.org/ebooks/1342.opds")

        feed.books.size shouldBe 2
        val book = mergeEditions(feed.books)!!
        book.authors shouldBe listOf("Jane Austen")
        book.language shouldBe "en"
        book.published.shouldBeNull()
        book.summary!! shouldStartWith "\"Pride and Prejudice\" by Jane Austen"
        book.subjects shouldContain "Love stories"
        book.subjects shouldNotContain "Text"
        book.related.first().url shouldBe "https://www.gutenberg.org/ebooks/author/68.opds"
        book.related.first().title shouldBe "By Austen, Jane"
        book.downloads.map { it.url.substringAfterLast('/') } shouldBe
            listOf("1342.epub.noimages", "1342.epub3.images", "1342.epub.images")
        chooseBookFile(book.downloads)!!.url shouldBe "https://www.gutenberg.org/ebooks/1342.epub3.images"
        chooseBookFile(book.downloads)!!.length shouldBe 24864457L
    }

    private infix fun List<String>.shouldNotContain(value: String) {
        (value in this) shouldBe false
    }

    @Test
    fun `reads Standard Ebooks' new releases and takes the compatible EPUB`() {
        val feed = parseBookFeed(
            fixture("standard_ebooks_new.xml"),
            "https://standardebooks.org/feeds/atom/new-releases",
        )

        feed.books.size shouldBe 2
        val book = feed.books.first()
        book.title shouldBe "Nemesis at Raynham Parva"
        book.authors shouldBe listOf("J. J. Connington")
        book.coverUrl!!.substringAfterLast('/') shouldBe "cover-thumbnail.jpg"
        book.summary!! shouldStartWith "A sudden spate of deaths"
        book.summary shouldNotContain "<"
        book.subjects shouldContain "Mystery"
        book.downloads.size shouldBe 2
        chooseBookFile(book.downloads)!!.url shouldBe
            "https://standardebooks.org/ebooks/j-j-connington/nemesis-at-raynham-parva/downloads/" +
            "j-j-connington_nemesis-at-raynham-parva.epub?source=feed"
        book.needsDetails shouldBe false
        feed.searchDescriptionUrl shouldBe "https://standardebooks.org/opensearch"
    }

    @Test
    fun `takes the OPDS template from an OpenSearch description`() {
        parseSearchDescription(
            fixture("standard_ebooks_opensearch.xml"),
            "https://standardebooks.org/opensearch",
        ) shouldBe "https://standardebooks.org/feeds/opds/all?query={searchTerms}&per-page={count}&page={startPage}"
    }

    @Test
    fun `reads an OPDS 2 feed`() {
        val feed = parseBookFeed(fixture("opds2.json"), "http://shelf.local:8080/opds/v2")

        feed.title shouldBe "Home Shelf"
        feed.sections shouldBe listOf(BookSection("Recently added", "http://shelf.local:8080/opds/recent"))
        feed.nextUrl shouldBe "http://shelf.local:8080/opds/v2?page=2"
        feed.searchTemplate shouldBe "http://shelf.local:8080/opds/v2/search{?query,title}"
        feed.facets.map { it.title to it.active } shouldBe listOf("All" to true, "English" to false)

        val (orchard, borrowed) = feed.books
        orchard.authors shouldBe listOf("Ada Fenwick", "Ben Okafor")
        orchard.summary shouldBe "A keeper of orchards.\n\nSecond part."
        orchard.coverUrl shouldBe "http://shelf.local:8080/opds/covers/1.jpg"
        orchard.subjects shouldBe listOf("Fantasy", "Gardens")
        orchard.downloads.map { it.url } shouldBe listOf("http://shelf.local:8080/opds/books/1.epub")
        orchard.restricted shouldBe false
        borrowed.downloads.shouldBeEmpty()
        borrowed.restricted shouldBe true
    }

    @Test
    fun `does not expand entities declared by a feed`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE feed [<!ENTITY secret SYSTEM "file:///etc/hosts">]>
            <feed xmlns="http://www.w3.org/2005/Atom"><title>&secret;</title></feed>
        """.trimIndent()

        parseBookFeed(xml.toByteArray(), "https://example.org/").title shouldBe "&secret;"
    }

    @Test
    fun `drops links that aren't web addresses`() {
        val xml = """
            <feed xmlns="http://www.w3.org/2005/Atom"><title>Odd</title>
            <entry><title>Local</title>
            <link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="file:///sdcard/a.epub"/>
            </entry></feed>
        """.trimIndent()

        val book = parseBookFeed(xml.toByteArray(), "https://example.org/").books.single()

        book.downloads.shouldBeEmpty()
        book.restricted shouldBe true
    }

    @Test
    fun `rejects pages that aren't catalogs`() {
        for (page in listOf("<!DOCTYPE html><html><body>Hi</body></html>", "{\"error\": 1}", "plain words", "")) {
            val error = assertThrows<BookCatalogException> {
                val _ = parseBookFeed(page.toByteArray(), "https://example.org/")
            }
            error.error shouldBe BookCatalogError.NotACatalog
        }
    }
}
