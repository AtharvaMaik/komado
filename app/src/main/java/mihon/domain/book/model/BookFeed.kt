package mihon.domain.book.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** One page of a catalog. All addresses in it are absolute http or https. */
data class BookFeed(
    val title: String,
    val entries: List<FeedEntry>,
    val nextUrl: String? = null,
    /** Search address with `{searchTerms}` or a URI template in it, when the feed gives it directly. */
    val searchTemplate: String? = null,
    /** OpenSearch description to read the search template from. */
    val searchDescriptionUrl: String? = null,
    val facets: List<BookFacet> = emptyList(),
) {
    val books: List<Book> get() = entries.filterIsInstance<Book>()
    val sections: List<BookSection> get() = entries.filterIsInstance<BookSection>()
}

/** A way to narrow or reorder a feed. */
data class BookFacet(
    val title: String,
    val url: String,
    val group: String? = null,
    val active: Boolean = false,
)

sealed interface FeedEntry

/** A link to another page of the catalog. */
data class BookSection(
    val title: String,
    val url: String,
    val description: String? = null,
) : FeedEntry

@Serializable
data class Book(
    val id: String,
    val title: String,
    val authors: List<String> = emptyList(),
    val summary: String? = null,
    val coverUrl: String? = null,
    val subjects: List<String> = emptyList(),
    val language: String? = null,
    /** When the book was first published, as the catalog writes it. */
    val published: String? = null,
    /** EPUB files that are free to download. */
    val downloads: List<BookFile> = emptyList(),
    /** Page with the rest of the book's details, for catalogs whose lists leave them out. */
    val detailUrl: String? = null,
    /** Other pages the catalog suggests from this book, such as more by its author. */
    val related: List<BookLink> = emptyList(),
    /** Whether the catalog offers the book, but not as a free EPUB. */
    val restricted: Boolean = false,
) : FeedEntry {
    /** Identifies the book within its catalog, the same before and after its details are loaded. */
    val key: String get() = detailUrl ?: id.ifEmpty { downloads.firstOrNull()?.url ?: title }

    /** Whether [detailUrl] has to be read to find out if the book can be downloaded. */
    val needsDetails: Boolean get() = detailUrl != null && downloads.isEmpty() && !restricted
}

@Serializable
data class BookFile(
    val url: String,
    val title: String? = null,
    val length: Long? = null,
    @Transient val form: Map<String, String> = emptyMap(),
)

@Serializable
data class BookLink(
    val title: String,
    val url: String,
)
