package mihon.data.book

import mihon.domain.book.model.Book
import mihon.domain.book.model.BookFacet
import mihon.domain.book.model.BookFeed
import mihon.domain.book.model.BookFile
import mihon.domain.book.model.BookLink
import mihon.domain.book.model.BookSection
import mihon.domain.book.model.FeedEntry
import mihon.domain.book.service.EPUB_MEDIA_TYPE
import mihon.domain.book.service.resolveBookUrl
import mihon.domain.book.service.resolveSearchTemplate
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

private const val ACQUISITION = "http://opds-spec.org/acquisition"
private const val FACET = "http://opds-spec.org/facet"
private const val MAX_SUBJECTS = 12
private const val MAX_RELATED = 6

private val freeAcquisitions = setOf(ACQUISITION, "$ACQUISITION/open-access", "enclosure")
private val coverRelations = listOf(
    "http://opds-spec.org/image",
    "http://opds-spec.org/cover",
    "x-stanza-cover-image",
    "http://opds-spec.org/image/thumbnail",
    "http://opds-spec.org/thumbnail",
    "x-stanza-cover-image-thumbnail",
)
private val pagingRelations = setOf("self", "start", "up", "related", "search", "next", "previous", "first", "last")
private val gutenbergBookPath = Regex("""/ebooks/(\d+)\.opds$""")
private val downloadCount = Regex("""\d+ downloads?""")

/** Jsoup's XML parser reads no document type definitions, so external entities are never fetched or expanded. */
private fun parseXml(content: ByteArray, url: String): Element? {
    val document = Jsoup.parse(content.inputStream(), null, url, Parser.xmlParser())
    return document.children().firstOrNull()
}

internal fun parseAtomFeed(content: ByteArray, url: String): BookFeed? {
    val root = parseXml(content, url) ?: return null
    val entries = when (root.localName) {
        "feed" -> root.childrenNamed("entry")
        // A single book's full entry is a document of its own
        "entry" -> listOf(root)
        else -> return null
    }
    val links = root.childrenNamed("link")
    val searchLinks = links.filter { it.attr("rel") == "search" }
    val host = url.toHttpUrlOrNull()?.host.orEmpty()
    val isGutenberg = host == "gutenberg.org" || host.endsWith(".gutenberg.org")

    return BookFeed(
        title = root.childText("title").orEmpty(),
        entries = entries.mapNotNull { parseEntry(it, url, isGutenberg) },
        nextUrl = links.firstOrNull { it.attr("rel") == "next" }?.href(url),
        searchTemplate = searchLinks
            .firstOrNull { "{" in it.attr("href") }
            ?.let { resolveSearchTemplate(url, it.attr("href")) },
        searchDescriptionUrl = searchLinks
            .firstOrNull { "opensearchdescription" in it.attr("type") }
            ?.href(url),
        facets = links.filter { it.attr("rel") == FACET }.mapNotNull { link ->
            BookFacet(
                title = link.attr("title").ifBlank { return@mapNotNull null },
                url = link.href(url) ?: return@mapNotNull null,
                group = link.attr("opds:facetGroup").ifBlank { null },
                active = link.attr("opds:activeFacet") == "true",
            )
        },
    )
}

/** The search template an OpenSearch description gives for Atom results. */
fun parseSearchDescription(content: ByteArray, url: String): String? {
    val root = parseXml(content, url) ?: return null
    val atomTemplates = root.childrenNamed("Url").filter { it.attr("type").startsWith("application/atom+xml") }
    val best = atomTemplates.firstOrNull { "opds-catalog" in it.attr("type") }
        ?: atomTemplates.firstOrNull()
        ?: return null
    return resolveSearchTemplate(url, best.attr("template"))
}

private fun parseEntry(entry: Element, feedUrl: String, isGutenberg: Boolean): FeedEntry? {
    val title = entry.childText("title") ?: return null
    val links = entry.childrenNamed("link")
    val acquisitions = links.filter(::isAcquisition)
    if (acquisitions.isNotEmpty()) return parseBook(entry, title, feedUrl, isGutenberg)

    val entryPage = links
        .firstOrNull { "type=entry" in it.attr("type") && it.attr("rel") != "self" }
        ?.href(feedUrl)
    if (entryPage != null) return parseBook(entry, title, feedUrl, isGutenberg).copy(detailUrl = entryPage)

    val navigation = links.firstOrNull { link ->
        val relation = link.attr("rel")
        val type = link.attr("type")
        relation !in pagingRelations &&
            (relation == "subsection" || type.startsWith("application/atom+xml") || "opds+json" in type)
    } ?: return null
    val pageUrl = navigation.href(feedUrl) ?: return null
    val description = entry.childElement("content")?.let(::plainText)
        ?: entry.childElement("summary")?.let(::plainText)

    val gutenbergId = if (isGutenberg) gutenbergBookPath.find(pageUrl)?.groupValues?.get(1) else null
    if (gutenbergId == null) return BookSection(title, pageUrl, description)

    // Gutenberg's lists show a book as a link to its page, with the author as the text and a placeholder icon
    return Book(
        id = entry.childText("id").orEmpty(),
        title = title,
        authors = listOfNotNull(description?.takeUnless(downloadCount::matches)),
        coverUrl = resolveBookUrl(pageUrl, "/cache/epub/$gutenbergId/pg$gutenbergId.cover.medium.jpg"),
        detailUrl = pageUrl,
    )
}

private fun isAcquisition(link: Element): Boolean {
    val relation = link.attr("rel")
    if (relation.startsWith(ACQUISITION)) return true
    // Plain Atom feeds attach books as enclosures, as podcasts do audio
    val type = link.attr("type")
    return relation == "enclosure" && listOf("epub", "mobipocket", "pdf", "kepub").any { it in type }
}

private fun parseBook(entry: Element, title: String, feedUrl: String, isGutenberg: Boolean): Book {
    val links = entry.childrenNamed("link")
    val acquisitions = links.filter(::isAcquisition)
    val downloads = acquisitions.mapNotNull { link ->
        val isFreeEpub = link.attr("rel") in freeAcquisitions &&
            link.attr("type").substringBefore(';').trim() == EPUB_MEDIA_TYPE
        val fileUrl = link.href(feedUrl) ?: return@mapNotNull null
        if (!isFreeEpub || ".kepub" in fileUrl) return@mapNotNull null
        BookFile(
            url = fileUrl,
            title = link.attr("title").ifBlank { null },
            length = link.attr("length").toLongOrNull()?.takeIf { it > 0 },
        )
    }

    val imageLink = coverRelations.firstNotNullOfOrNull { relation ->
        links.firstOrNull { it.attr("rel") == relation }?.href(feedUrl)
    }
    val mediaThumbnail = entry.childElement("thumbnail")
        ?.let { resolveBookUrl(feedUrl, it.attr("url")) }

    val authors = entry.childrenNamed("author")
        .mapNotNull { it.childText("name") }
        .map { if (isGutenberg) givenNameFirst(it) else it }

    val subjects = entry.childrenNamed("category")
        .filterNot { it.attr("scheme").endsWith("/DCMIType") || it.attr("scheme").endsWith("/LCC") }
        .mapNotNull { category ->
            category.attr("label").ifBlank { category.attr("term") }.ifBlank { null }
        }
        .distinct()
        .take(MAX_SUBJECTS)

    val related = links
        .filter { it.attr("rel") == "related" && it.attr("type").startsWith("application/atom+xml") }
        .mapNotNull { link ->
            BookLink(
                title = link.attr("title").removeSuffix("…").ifBlank { return@mapNotNull null },
                url = link.href(feedUrl) ?: return@mapNotNull null,
            )
        }
        .take(MAX_RELATED)

    return Book(
        id = entry.childText("id").orEmpty(),
        title = title,
        authors = authors,
        summary = if (isGutenberg) gutenbergSummary(entry) else summaryOf(entry),
        coverUrl = imageLink ?: mediaThumbnail,
        subjects = subjects,
        language = entry.childText("language"),
        published = entry.childText("issued"),
        downloads = downloads,
        related = related,
        restricted = downloads.isEmpty(),
    )
}

private fun summaryOf(entry: Element): String? {
    return entry.childElement("content")?.let(::plainText)
        ?: entry.childElement("summary")?.let(::plainText)
}

/** Gutenberg's content is the whole catalog record; only its summary paragraph is about the book. */
private fun gutenbergSummary(entry: Element): String? {
    val paragraph = entry.childElement("content")
        ?.getAllElements()
        ?.firstOrNull { it.localName == "p" && it.text().startsWith("Summary:") }
    return paragraph?.text()?.removePrefix("Summary:")?.trim()?.ifEmpty { null }
        ?: entry.childElement("summary")?.let(::plainText)
}

/** The text of a `content` or `summary` element, whether it's plain, escaped HTML or XHTML. */
private fun plainText(element: Element): String? {
    val markup = when (element.attr("type")) {
        "xhtml" -> element.html()
        "html", "text/html" -> element.wholeText()
        else -> return element.wholeText().trim().ifEmpty { null }
    }
    return htmlToPlainText(markup)
}

/** Keeps the words and paragraph breaks of [html] and drops the rest. */
internal fun htmlToPlainText(html: String): String? {
    val body = Jsoup.parseBodyFragment(html).body()
    body.select("script, style").remove()
    val paragraphs = body.select("p, li")
        .map { it.text() }
        .filter { it.isNotBlank() }
    val text = if (paragraphs.isEmpty()) body.text() else paragraphs.joinToString("\n\n")
    return text.trim().ifEmpty { null }
}

/** "Austen, Jane" as "Jane Austen"; names with titles or dates are left alone. */
private fun givenNameFirst(name: String): String {
    val parts = name.split(", ")
    return if (parts.size == 2) "${parts[1]} ${parts[0]}" else name
}

private val Element.localName: String get() = tagName().substringAfter(':')

private fun Element.childrenNamed(name: String): List<Element> = children().filter { it.localName == name }

private fun Element.childElement(name: String): Element? = children().firstOrNull { it.localName == name }

private fun Element.childText(name: String): String? = childElement(name)?.text()?.ifBlank { null }

private fun Element.href(base: String): String? = resolveBookUrl(base, attr("href"))
