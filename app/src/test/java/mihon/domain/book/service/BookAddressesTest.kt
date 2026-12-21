package mihon.domain.book.service

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookFile
import org.junit.jupiter.api.Test

class BookAddressesTest {

    @Test
    fun `resolves relative links and refuses other schemes`() {
        val base = "https://books.example.org/opds/root"

        resolveBookUrl(base, "new") shouldBe "https://books.example.org/opds/new"
        resolveBookUrl(base, "/a?b=1") shouldBe "https://books.example.org/a?b=1"
        resolveBookUrl(base, "//cdn.example.org/c.jpg") shouldBe "https://cdn.example.org/c.jpg"
        resolveBookUrl(base, "data:image/png;base64,AAAA").shouldBeNull()
        resolveBookUrl(base, "javascript:alert(1)").shouldBeNull()
        resolveBookUrl(base, "").shouldBeNull()
        resolveSearchTemplate(base, "/find/{searchTerms}") shouldBe "https://books.example.org/find/{searchTerms}"
    }

    @Test
    fun `completes a typed address`() {
        normalizeCatalogAddress(" books.example.org/opds ").toString() shouldBe "https://books.example.org/opds"
        normalizeCatalogAddress("http://192.168.1.4:8080/opds").toString() shouldBe "http://192.168.1.4:8080/opds"
        normalizeCatalogAddress("ftp://example.org").shouldBeNull()
        normalizeCatalogAddress("https://me:secret@example.org").shouldBeNull()
        normalizeCatalogAddress("two words").shouldBeNull()
        normalizeCatalogAddress("").shouldBeNull()
    }

    @Test
    fun `encodes the search term into the template`() {
        expandSearchTemplate("https://e.org/s?query={searchTerms}", "war & peace") shouldBe
            "https://e.org/s?query=war%20%26%20peace"
        expandSearchTemplate("https://e.org/s/{searchTerms}", "a/b?c") shouldBe "https://e.org/s/a%2Fb%3Fc"
        expandSearchTemplate(
            "https://e.org/all?q={searchTerms}&n={count}&page={startPage}&lang={language?}",
            "oz",
        ) shouldBe "https://e.org/all?q=oz&n=30&page=1&lang="
        expandSearchTemplate("https://e.org/search{?query,title}", "é") shouldBe "https://e.org/search?query=%C3%A9"
        expandSearchTemplate("https://e.org/search?v=2{&query}", "x") shouldBe "https://e.org/search?v=2&query=x"
    }

    @Test
    fun `sends a login only to the catalog's own host`() {
        val catalog = BookCatalog("1", "Shelf", "https://shelf.example.org/opds", username = "ann")
        val header = "Basic YW5uOnB3"

        bookAuthorization(catalog, "pw", "https://shelf.example.org/covers/1.jpg") shouldBe header
        bookAuthorization(catalog, "pw", "https://cdn.example.org/1.jpg").shouldBeNull()
        bookAuthorization(catalog, "pw", "https://shelf.example.org:8443/1.jpg").shouldBeNull()
        bookAuthorization(catalog, "pw", "http://shelf.example.org/opds").shouldBeNull()
        bookAuthorization(catalog.copy(username = null), "pw", catalog.url).shouldBeNull()

        val plain = catalog.copy(url = "http://shelf.example.org/opds")
        bookAuthorization(plain, "pw", "http://shelf.example.org/a") shouldBe header
        bookAuthorization(plain, "pw", "https://shelf.example.org/a") shouldBe header
    }

    @Test
    fun `prefers the fullest EPUB`() {
        val noImages = BookFile("https://e.org/1.epub.noimages", "EPUB (no images)")
        val images = BookFile("https://e.org/1.epub.images", "EPUB")
        val epub3 = BookFile("https://e.org/1.epub3.images", "EPUB3")
        val advanced = BookFile("https://e.org/book_advanced.epub", "Advanced epub")
        val compatible = BookFile("https://e.org/book.epub", "Recommended compatible epub")

        chooseBookFile(listOf(noImages, images, epub3)) shouldBe epub3
        chooseBookFile(listOf(noImages, images)) shouldBe images
        chooseBookFile(listOf(advanced, compatible)) shouldBe compatible
        chooseBookFile(listOf(noImages)) shouldBe noImages
        chooseBookFile(emptyList()).shouldBeNull()
    }
}
