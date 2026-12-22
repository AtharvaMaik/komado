package mihon.data.book

import android.content.Context
import android.webkit.WebSettings
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.model.BookFeed
import mihon.domain.book.model.BookFile
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.net.URLDecoder
import kotlin.time.Duration.Companion.minutes

private const val MAX_EPUB_BYTES = 512L * 1024 * 1024
private val formatPrefix = Regex("""^(?:\s*\[[^]]*(?:PDF|EPUB)[^]]*]\s*)+""", RegexOption.IGNORE_CASE)
private val downloadSuffix = Regex("""\s+Download\s*$""", RegexOption.IGNORE_CASE)

// Use the same Android WebView session for the catalog and its covers. A background
// image request must not clear the session or open its own verification flow.
internal fun OkHttpClient.oceanClient(context: Context): OkHttpClient {
    val agent = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
    return newBuilder()
        .apply { interceptors().removeAll { it is CloudflareInterceptor } }
        .addInterceptor { chain ->
            val request = chain.request()
            chain.proceed(if (agent == null) request else request.newBuilder().header("User-Agent", agent).build())
        }
        .build()
}

internal class CatalogImageCalls(
    private val network: Lazy<OkHttpClient>,
    oceanClient: () -> OkHttpClient,
) : Call.Factory {
    private val ocean by lazy(oceanClient)

    override fun newCall(request: Request): Call {
        val client = if (request.url.resourceHost()) ocean else network.value
        return client.newCall(request)
    }
}

internal class OceanOfPdfSource(
    network: OkHttpClient,
    private val pageReader: suspend (String, Boolean) -> String,
) {

    private val client = network.newBuilder()
        // Challenge pages can be returned as HTTP 200 and must never survive a retry.
        .cache(null)
        .followRedirects(false)
        .callTimeout(10.minutes)
        .build()

    suspend fun feed(url: String, fresh: Boolean): BookFeed {
        if (url.toHttpUrlOrNull()?.catalogHost() != true) changed()
        val address = if (url == BookCatalog.OceanOfPdf.url) url + "?s=classics" else url
        val page = Jsoup.parse(pageReader(address, fresh), address)
        if (page.title().startsWith("Just a moment", true) || page.getElementById("challenge-form") != null) {
            throw BookCatalogException(BookCatalogError.Verification(address))
        }
        val details = page.mainArticle()
        if (details != null) {
            val book = details.book(url, single = true) ?: changed()
            return BookFeed(book.title, listOf(book))
        }
        val books = page.select("article").mapNotNull { it.book(url, single = false) }
        if (books.isEmpty() && page.selectFirst(".no-results, .not-found, body.search-no-results") == null &&
            !page.text().contains("Sorry, no content matched", ignoreCase = true)
        ) {
            changed()
        }
        val next = page.selectFirst("a[rel=next], .pagination-next a, a.next, link[rel=next]")?.catalogLink()
        return BookFeed(BookCatalog.OceanOfPdf.name, books, nextUrl = next)
    }

    suspend fun download(url: String, save: suspend (Call, Response, Long) -> Unit) {
        val address = url.toHttpUrlOrNull()?.takeIf { it.resourceHost() } ?: changed()
        var request = Request.Builder().url(address).build()
        repeat(6) {
            if (!request.url.resourceHost()) changed()
            val call = client.newCall(request)
            call.await().use { response ->
                if (response.isRedirect) {
                    val next = response.header("Location")?.let { request.url.resolve(it) } ?: changed()
                    request = request.newBuilder().url(next).build()
                    return@repeat
                }
                if (response.isChallenge()) {
                    val root = request.url.newBuilder().encodedPath("/").query(null).fragment(null).build()
                    throw BookCatalogException(BookCatalogError.Verification(root.toString()))
                }
                if (response.code == 403 || response.code == 401) {
                    throw BookCatalogException(BookCatalogError.Login)
                }
                if (response.code == 404) throw BookCatalogException(BookCatalogError.NotFound)
                if (!response.isSuccessful) throw BookCatalogException(BookCatalogError.Server)
                if (!response.isZip()) changed()
                return save(call, response, MAX_EPUB_BYTES)
            }
        }
        changed()
    }
}

internal fun oceanPageError(url: String, status: Int, challenge: Boolean): BookCatalogError {
    return when {
        challenge -> BookCatalogError.Verification(url)
        status == 404 -> BookCatalogError.NotFound
        status == 401 || status == 403 -> BookCatalogError.Login
        else -> BookCatalogError.Server
    }
}

private fun Response.isChallenge(): Boolean {
    if (header("cf-mitigated").equals("challenge", ignoreCase = true)) return true
    if (isZip()) return false
    val prefix = peekBody(64 * 1024).string()
    return prefix.contains("<title>Just a moment", ignoreCase = true) ||
        prefix.contains("id=\"challenge-form\"") || prefix.contains("id='challenge-form'")
}

private fun Response.isZip(): Boolean = body.source().peek().use { it.request(4) && it.readInt() == 0x504b0304 }

private fun Document.mainArticle(): Element? {
    return selectFirst("main article:has(h1), article.single, body.single article, article:has(h1.entry-title)")
        ?: selectFirst("main:has(h1.entry-title):not(:has(article))")
}

private fun Element.book(url: String, single: Boolean): Book? {
    val heading = if (single) selectFirst("h1.entry-title, h1") else selectFirst("a.entry-title-link, .entry-title a")
    val link = if (single) url else heading?.catalogLink() ?: return null
    val text = heading?.text()?.replace(formatPrefix, "")?.replace(downloadSuffix, "") ?: return null
    val fields = select(".postmetainfo strong, .entry-content li strong").associate { label ->
        val value = when (val sibling = label.nextSibling()) {
            is TextNode -> sibling.text()
            is Element -> sibling.text()
            else -> ""
        }
        label.text().trimEnd(':', ' ').lowercase() to value.trim(' ', ':')
    }
    val author = (fields["author"] ?: fields["author name"])?.ifBlank { null } ?: text.substringAfterLast(" by ", "")
    val title = text.removeSuffix(" by $author").trim().ifEmpty { return null }
    val image = selectFirst("img.entry-image, img.wp-post-image, .entry-content img") ?: selectFirst("img")
    val cover = image?.let {
        listOf("data-lazy-src", "data-src", "src").firstNotNullOfOrNull { key ->
            it.absUrl(key).toHttpUrlOrNull()?.takeIf { address -> address.isHttps }?.toString()
        }
    }
    val document = ownerDocument()
    val fallbackCover = if (single) {
        document?.selectFirst("meta[property=og:image]")?.absUrl("content")?.takeIf { it.startsWith("https://") }
    } else {
        null
    }
    val summary = if (single) {
        select(".entry-content p").map { it.text() }
            .filter {
                it.length > 80 && !it.contains("free download", true) && !it.startsWith("[PDF]") &&
                    !it.startsWith("Here is a quick description") && !it.contains("Click on below buttons", true)
            }
            .joinToString("\n\n").take(4000).ifBlank { null }
    } else {
        null
    }
    val download = if (single) epubFile() else null
    val genres = fields["genre"] ?: fields["book genre"]
    return Book(
        id = link,
        title = title,
        authors = listOfNotNull(author.ifBlank { null }),
        coverUrl = cover ?: fallbackCover,
        summary = summary,
        subjects = genres?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
        language = fields["language"]?.ifBlank { null },
        detailUrl = link,
        downloads = listOfNotNull(download),
        restricted = single && download == null,
    )
}

private fun Element.epubFile(): BookFile? {
    for (form in select("form[action]")) {
        if (form.closest("aside, .related-posts, .sharedaddy") != null) continue
        val name = form.selectFirst("input[name=filename]")?.attr("value") ?: continue
        if (!name.endsWith(".epub", ignoreCase = true)) continue
        val id = form.selectFirst("input[name=id]")?.attr("value")?.takeIf { it.isNotBlank() } ?: continue
        val action = form.absUrl("action").toHttpUrlOrNull()?.takeIf { it.resourceHost() } ?: continue
        return BookFile(action.toString(), form = mapOf("id" to id, "filename" to name))
    }
    return epubLink()?.let { BookFile(it.toString()) }
}

private fun Element.epubLink(): HttpUrl? = select("a[href]").firstNotNullOfOrNull { link ->
    if (link.closest("aside, .related-posts, .sharedaddy") != null) return@firstNotNullOfOrNull null
    link.absUrl("href").toHttpUrlOrNull()?.takeIf {
        it.resourceHost() && it.encodedPath.endsWith(".epub", true)
    }
}

private fun Element.catalogLink() = absUrl("href").toHttpUrlOrNull()?.takeIf { it.catalogHost() }?.toString()

private val attachmentName = Regex("""filename\*?\s*=\s*(?:UTF-8''|")?([^";]+)""", RegexOption.IGNORE_CASE)

internal fun HttpUrl.matchesOceanFile(expected: String, disposition: String?, mime: String?): Boolean {
    if (!resourceHost()) return false
    val attachment = attachmentName.find(disposition.orEmpty())?.groupValues?.get(1)
    val name = if (attachment != null) {
        runCatching { URLDecoder.decode(attachment, "UTF-8") }.getOrNull() ?: return false
    } else {
        pathSegments.last()
    }
    if (!name.endsWith(".epub", true)) {
        return attachment == null && mime == "application/epub+zip"
    }
    fun key(value: String) = value.substringAfterLast('/').lowercase()
        .removePrefix("_oceanofpdf.com_").filter(Char::isLetterOrDigit)
    return key(name) == key(expected)
}

private fun HttpUrl.onDomain(domain: String): Boolean {
    return isHttps && port == 443 && username.isEmpty() && password.isEmpty() &&
        (host == domain || host.endsWith(".$domain"))
}

internal fun HttpUrl.catalogHost() = onDomain("oceanofpdf.com")

internal fun HttpUrl.resourceHost() = catalogHost() || onDomain("degital5.com")

private fun changed(): Nothing = throw BookCatalogException(BookCatalogError.SourceChanged)
