package mihon.data.book

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookFacet
import mihon.domain.book.model.BookFeed
import mihon.domain.book.model.BookFile
import mihon.domain.book.model.BookSection
import mihon.domain.book.service.EPUB_MEDIA_TYPE
import mihon.domain.book.service.resolveBookUrl
import mihon.domain.book.service.resolveSearchTemplate

private const val ACQUISITION = "http://opds-spec.org/acquisition"
private val freeRelations = setOf(ACQUISITION, "$ACQUISITION/open-access")

/** Reads an OPDS 2 feed, or null when [root] isn't one. */
internal fun parseOpds2Feed(root: JsonElement, url: String): BookFeed? {
    val feed = root as? JsonObject ?: return null
    val metadata = feed["metadata"] as? JsonObject ?: return null
    val links = feed.objects("links")
    val searchLink = links.firstOrNull { "search" in it.strings("rel") }
    val searchHref = searchLink?.string("href")
    val isTemplate = searchHref != null && "{" in searchHref

    // Groups are titled slices of the catalog, shown as their link followed by their books
    val groups = feed.objects("groups")
    val groupSections = groups.mapNotNull { group ->
        val title = (group["metadata"] as? JsonObject)?.string("title") ?: return@mapNotNull null
        val self = group.objects("links").firstOrNull() ?: return@mapNotNull null
        val target = self.string("href")?.let { resolveBookUrl(url, it) } ?: return@mapNotNull null
        BookSection(title, target)
    }
    val navigation = (listOf(feed) + groups)
        .flatMap { it.objects("navigation") }
        .mapNotNull { parseNavigation(it, url) }
    val books = (listOf(feed) + groups)
        .flatMap { it.objects("publications") }
        .mapNotNull { parsePublication(it, url) }
        .distinctBy { it.key }

    return BookFeed(
        title = metadata.string("title").orEmpty(),
        entries = navigation + groupSections + books,
        nextUrl = links.firstOrNull { "next" in it.strings("rel") }
            ?.string("href")
            ?.let { resolveBookUrl(url, it) },
        searchTemplate = searchHref?.takeIf { isTemplate }?.let { resolveSearchTemplate(url, it) },
        searchDescriptionUrl = searchHref
            ?.takeIf { !isTemplate && "opensearchdescription" in searchLink.string("type").orEmpty() }
            ?.let { resolveBookUrl(url, it) },
        facets = feed.objects("facets").flatMap { facet ->
            val group = (facet["metadata"] as? JsonObject)?.string("title")
            facet.objects("links").mapNotNull { link ->
                BookFacet(
                    title = link.string("title") ?: return@mapNotNull null,
                    url = link.string("href")?.let { resolveBookUrl(url, it) } ?: return@mapNotNull null,
                    group = group,
                    active = "self" in link.strings("rel"),
                )
            }
        },
    )
}

private fun parseNavigation(link: JsonObject, url: String): BookSection? {
    val title = link.string("title") ?: return null
    val target = link.string("href")?.let { resolveBookUrl(url, it) } ?: return null
    return BookSection(title, target)
}

private fun parsePublication(publication: JsonObject, url: String): Book? {
    val metadata = publication["metadata"] as? JsonObject ?: return null
    val title = metadata.localized("title") ?: return null
    val links = publication.objects("links")
    val downloads = links.mapNotNull { link ->
        val relations = link.strings("rel")
        val isFree = relations.isEmpty() || relations.any { it in freeRelations }
        val isEpub = link.string("type")?.substringBefore(';')?.trim() == EPUB_MEDIA_TYPE
        if (!isFree || !isEpub) return@mapNotNull null
        BookFile(
            url = link.string("href")?.let { resolveBookUrl(url, it) } ?: return@mapNotNull null,
            title = link.string("title"),
            length = link.string("length")?.toLongOrNull()?.takeIf { it > 0 },
        )
    }
    val coverUrl = publication.objects("images")
        .maxByOrNull { it.string("width")?.toIntOrNull() ?: 0 }
        ?.string("href")
        ?.let { resolveBookUrl(url, it) }

    return Book(
        id = metadata.string("identifier")
            ?: links.firstOrNull { "self" in it.strings("rel") }?.string("href").orEmpty(),
        title = title,
        authors = metadata.names("author"),
        summary = metadata.string("description")?.let(::htmlToPlainText),
        coverUrl = coverUrl,
        subjects = metadata.names("subject"),
        language = metadata.strings("language").firstOrNull(),
        published = metadata.string("published"),
        downloads = downloads,
        restricted = downloads.isEmpty(),
    )
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }

private fun JsonObject.objects(key: String): List<JsonObject> {
    return (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
}

/** A value OPDS 2 allows to be one string or several. */
private fun JsonObject.strings(key: String): List<String> {
    val value = this[key] ?: return emptyList()
    val items = value as? JsonArray ?: listOf(value)
    return items.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
}

/** Text that may be given per language, as `{"en": "Title"}`. */
private fun JsonObject.localized(key: String): String? {
    val byLanguage = this[key] as? JsonObject ?: return string(key)
    return byLanguage.string("en") ?: byLanguage.keys.firstNotNullOfOrNull { byLanguage.string(it) }
}

/** Contributors or subjects, each a name or an object with one. */
private fun JsonObject.names(key: String): List<String> {
    val value = this[key] ?: return emptyList()
    val items = value as? JsonArray ?: listOf(value)
    return items.mapNotNull { item ->
        when (item) {
            is JsonPrimitive -> item.contentOrNull
            is JsonObject -> item.localized("name")
            else -> null
        }
    }
}
