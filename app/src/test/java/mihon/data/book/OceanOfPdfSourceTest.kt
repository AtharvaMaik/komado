package mihon.data.book

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.service.expandSearchTemplate
import mihon.domain.book.service.withDetails
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test

class OceanOfPdfSourceTest {

    private val catalog = BookCatalog.OceanOfPdf
    private val detail = catalog.url + "glass/"
    private val listing = """
        <article class="post">
          <a class="entry-title-link" href="/glass/">[PDF] [EPUB] Glass by A. Writer Download</a>
          <img data-lazy-src="/covers/glass.jpg" src="data:image/gif;base64,AA">
          <div class="postmetainfo"><strong>Author:</strong> A. Writer<br><strong>Language:</strong> English</div>
        </article>
        <li class="pagination-next"><a href="/page/2/?s=glass">Next</a></li>
    """.trimIndent()
    private val page = """
        <body class="single"><article><h1 class="entry-title">Glass by A. Writer</h1>
          <form action="/file"><input name="filename" value="Glass.pdf"><input name="id" value="1"></form>
          <form action="https://files.degital5.com/file">
            <input name="filename" value="Glass.epub"><input name="id" value="2">
          </form>
        </article></body>
    """.trimIndent()

    @Test
    fun `verification rejects a different book on the same host`() {
        val url = "https://files.degital5.com/Glass.epub?key=abc".toHttpUrl()
        url.matchesOceanFile("Glass.epub", null, null) shouldBe true
        url.matchesOceanFile("Ice.epub", null, "application/epub+zip") shouldBe false
        url.matchesOceanFile("Glass.epub", "attachment; filename=\"Ice.epub\"", null) shouldBe false
        val signed = "https://files.degital5.com/download?id=2".toHttpUrl()
        signed.matchesOceanFile("Glass.epub", "filename*=UTF-8''Glass%2Eepub", null) shouldBe true
        signed.matchesOceanFile("Glass.epub", null, "application/epub+zip") shouldBe true
    }

    @Test
    fun `native search preserves covers metadata and page links`() = runTest {
        val search = expandSearchTemplate(checkNotNull(catalog.searchTemplate), "Glass & Ice")
        search shouldBe "https://oceanofpdf.com/?s=Glass%20%26%20Ice"
        val source = source { if (it.url.toString() == search) listing else page }
        val feed = source.feed(search, false)
        feed.nextUrl shouldBe catalog.url + "page/2/?s=glass"
        val listed = feed.books.single()
        listed.title shouldBe "Glass"
        listed.authors shouldBe listOf("A. Writer")
        listed.coverUrl shouldBe catalog.url + "covers/glass.jpg"
        listed.language shouldBe "English"
        listed.needsDetails shouldBe true
        val book = withDetails(listed, source.feed(detail, false).books.single())
        book.key shouldBe listed.key
        book.downloads.single().url shouldBe "https://files.degital5.com/file"
        book.coverUrl shouldBe listed.coverUrl
    }

    @Test
    fun `only the EPUB form is offered and its verified resource is streamed`() = runTest {
        val requests = mutableListOf<Request>()
        val source = source {
            requests.add(it)
            when (it.url.encodedPath) {
                "/glass/" -> page
                else -> "PK\u0003\u0004book"
            }
        }
        var saved = ""
        val file = source.feed(detail, false).books.single().downloads.single()
        file.form shouldBe mapOf("id" to "2", "filename" to "Glass.epub")
        val verified = "https://files.degital5.com/Glass.epub?key=abc"
        source.download(verified) { _, response, _ -> saved = response.body.string() }
        requests.map { it.method } shouldBe listOf("GET", "GET")
        requests.last().url.toString() shouldBe "https://files.degital5.com/Glass.epub?key=abc"
        saved shouldBe "PK\u0003\u0004book"
    }

    @Test
    fun `pdf only pages do not offer a download`() = runTest {
        val source = source { page.replace("Glass.epub", "Glass.pdf") }
        val book = source.feed(detail, false).books.single()
        book.restricted shouldBe true
        book.downloads.isEmpty() shouldBe true
    }

    @Test
    fun `verification and empty results are distinct`() = runTest {
        val empty = source { """<body class="search-no-results"></body>""" }
        empty.feed(catalog.url, true).books.isEmpty() shouldBe true
        val challenge = source { "<title>Just a moment...</title>" }
        shouldThrow<BookCatalogException> { challenge.feed(catalog.url, true) }.error shouldBe
            BookCatalogError.Verification(catalog.url + "?s=classics")
    }

    @Test
    fun `never follows an untrusted resource or saves an HTML page`() = runTest {
        val links = listOf("https://oceanofpdf.com.invalid/book.epub", "http://oceanofpdf.com/book.epub", "/bad.epub")
        for (url in links) {
            val requests = mutableListOf<Request>()
            val source = source(redirect = 302 to url) {
                requests.add(it)
                "<html>Unavailable</html>"
            }
            shouldThrow<BookCatalogException> {
                source.download(catalog.url + "file") { _, _, _ -> error("Unexpected download") }
            }.error shouldBe BookCatalogError.SourceChanged
            requests.size shouldBe if (url.startsWith("/")) 2 else 1
        }
    }

    @Test
    fun `verification targets the challenged query and an ordinary denial stays an error`() = runTest {
        val query = catalog.url + "?s=Austen"
        val challenge = source(code = 403, challenge = true) { "" }
        shouldThrow<BookCatalogException> { challenge.feed(query, false) }.error shouldBe
            BookCatalogError.Verification(query)
        val denied = source(code = 403) { "" }
        shouldThrow<BookCatalogException> { denied.feed(query, false) }.error shouldBe BookCatalogError.Login
    }

    @Test
    fun `a related ebook cannot turn a PDF only title into a download`() = runTest {
        val pdfOnly = page.replace("Glass.epub", "Glass.pdf")
            .replace("</article>", """<aside><a href="/other.epub">Other</a></aside></article>""")
        val source = source { pdfOnly + """<a href="/another.epub">Another</a>""" }
        source.feed(detail, false).books.single().restricted shouldBe true
        shouldThrow<BookCatalogException> {
            source.download(detail) { _, _, _ -> error("Unrelated file saved") }
        }.error shouldBe BookCatalogError.SourceChanged
    }

    @Test
    fun `a challenge on a signed download never exposes the token`() = runTest {
        val source = source { """<form id="challenge-form"></form>""" }
        shouldThrow<BookCatalogException> {
            source.download(catalog.url + "get?token=sample") { _, _, _ -> error("Unexpected download") }
        }.error shouldBe BookCatalogError.Verification(catalog.url)
    }

    @Test
    fun `redirects never replay form fields on a file request`() = runTest {
        for (status in listOf(307, 308)) {
            val requests = mutableListOf<Request>()
            val source = source(redirect = status to "/next") {
                requests.add(it)
                if (it.url.encodedPath == "/glass/") page else "PK\u0003\u0004book"
            }
            source.download(catalog.url + "file") { _, _, _ -> }
            requests.map { it.method } shouldBe listOf("GET", "GET")
            val other = source(redirect = status to "https://example.org/next") { page }
            shouldThrow<BookCatalogException> {
                other.download(catalog.url + "file") { _, _, _ -> error("Cross-host request") }
            }.error shouldBe BookCatalogError.SourceChanged
        }
    }

    @Test
    fun `only Ocean images use the verification session`() {
        val normal = OkHttpClient.Builder().addInterceptor { error("No network") }.build()
        var starts = 0
        val images = CatalogImageCalls(lazy { normal }) {
            starts++
            normal
        }
        images.newCall(Request.Builder().url("https://anotheroceanofpdf.com/a.jpg").build()).cancel()
        starts shouldBe 0
        images.newCall(Request.Builder().url(catalog.url + "cover.jpg").build()).cancel()
        starts shouldBe 1
    }

    private fun source(
        code: Int = 200,
        challenge: Boolean = false,
        redirect: Pair<Int, String>? = null,
        content: (Request) -> String,
    ): OceanOfPdfSource {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .apply {
                    if (redirect != null && request.url.encodedPath == "/file") {
                        code(redirect.first)
                        header("Location", redirect.second)
                    }
                }
                .apply { if (challenge) header("cf-mitigated", "challenge") }
                .message("OK")
                .body(content(request).toResponseBody())
                .build()
        }.build()
        return OceanOfPdfSource(client) { url, _ ->
            val html = content(Request.Builder().url(url).build())
            if (code >= 400) throw BookCatalogException(oceanPageError(url, code, challenge))
            html
        }
    }
}
